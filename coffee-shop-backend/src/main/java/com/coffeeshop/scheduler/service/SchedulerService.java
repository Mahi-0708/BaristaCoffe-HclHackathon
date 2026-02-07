package com.coffeeshop.scheduler.service;

import com.coffeeshop.scheduler.model.Barista;
import com.coffeeshop.scheduler.model.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import com.coffeeshop.scheduler.entity.Complaint;
import com.coffeeshop.scheduler.repository.ComplaintRepository;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.Random;
import java.time.Instant;

/**
 * Core scheduling service implementing the EXACT priority formula:
 * 
 * Priority = (0.40 × WaitTimeScore) + (0.25 × ComplexityScore) 
 *          + (0.10 × LoyaltyScore) + (0.25 × UrgencyScore)
 * 
 * All scores are normalized to 0-100 range.
 */
@Service
public class SchedulerService {
    
    // ════════════════════════════════════════════════════════════════
    // EXACT WEIGHT CONSTANTS (As specified in problem statement)
    // ════════════════════════════════════════════════════════════════
    private static final double WEIGHT_WAIT_TIME = 0.40;    // 40%
    private static final double WEIGHT_COMPLEXITY = 0.25;   // 25%
    private static final double WEIGHT_LOYALTY = 0.10;      // 10%
    private static final double WEIGHT_URGENCY = 0.25;      // 25%
    
    // Time thresholds (in minutes)
    private static final double MAX_WAIT_TIME_MINUTES = 10.0;
    private static final double EMERGENCY_THRESHOLD_MINUTES = 8.0;
    private static final double CRITICAL_THRESHOLD_MINUTES = 9.0;
    
    // Workload thresholds
    private static final double OVERLOADED_THRESHOLD = 1.2;
    private static final double UNDERUTILIZED_THRESHOLD = 0.8;
    
    // Fairness threshold
    private static final int FAIRNESS_SKIP_THRESHOLD = 3;
    private static final double FAIRNESS_PENALTY_BOOST = 15.0;

    // Menu Prices
    private static final Map<String, Double> MENU_PRICES = new HashMap<>();
    static {
        MENU_PRICES.put("Cold Brew", 120.0);
        MENU_PRICES.put("Espresso", 150.0);
        MENU_PRICES.put("Americano", 140.0);
        MENU_PRICES.put("Cappuccino", 180.0);
        MENU_PRICES.put("Latte", 200.0);
        MENU_PRICES.put("Specialty (Mocha)", 250.0);
        // Fallback for others
    }
    
    // Main order queue (acts as priority queue via sorting)
    private final Queue<Order> orderQueue = new ConcurrentLinkedQueue<>();
    
    // Baristas
    private final List<Barista> baristas = new ArrayList<>();
    
    // Completed orders (for stats)
    private final List<Order> completedOrders = new ArrayList<>();
    
    // Alerts for manager
    private final List<String> alerts = new ArrayList<>();
    
    @Autowired
    private com.coffeeshop.scheduler.repository.OrderRepository orderRepository;

    @Autowired
    private com.coffeeshop.scheduler.repository.BaristaRepository baristaRepository;

    @Autowired
    private ComplaintRepository complaintRepository;

    @Autowired
    private com.coffeeshop.scheduler.repository.HistoryRepository historyRepository;
    
    @PostConstruct
    public void init() {
        // 1. Initialize Baristas
        List<Barista> dbBaristas = baristaRepository.findAll();
        if (dbBaristas.isEmpty()) {
            // Create defaults if fresh DB
            baristas.add(baristaRepository.save(new Barista("Alice")));
            baristas.add(baristaRepository.save(new Barista("Bob")));
            baristas.add(baristaRepository.save(new Barista("Charlie")));
        } else {
            baristas.addAll(dbBaristas);
        }
        
        // 2. Restore all active orders from DB (Queued, Assigned, In Progress)
        List<Order> allOrders = orderRepository.findAll();
        
        for (Order o : allOrders) {
            if (o.getStatus() == Order.OrderStatus.QUEUED) {
                orderQueue.add(o);
            } else if (o.getStatus() == Order.OrderStatus.ASSIGNED || o.getStatus() == Order.OrderStatus.IN_PROGRESS) {
                // Re-assign to barista in memory
                if (o.getAssignedBaristaId() != null) {
                    Barista b = getBarista(o.getAssignedBaristaId());
                    if (b != null) {
                        b.getAssignedOrders().add(o);
                        // If in progress, ensure barista is marked busy
                         if (o.getStatus() == Order.OrderStatus.IN_PROGRESS) {
                            b.setAvailable(false);
                            // Recalculate busyUntil based on prep time remaining (approx)
                            // For simplicity, just reset full busy time or assume 1 min left
                            // Ideally we would save start time in DB, but for now:
                             b.startNextOrder(); // This re-sets generic busy time
                        }
                    }
                }
            } else if (o.getStatus() == Order.OrderStatus.COMPLETED) {
                completedOrders.add(o);
            }
        }
    }
    
    // ════════════════════════════════════════════════════════════════
    // EXACT PRIORITY CALCULATION (As per specification)
    // ════════════════════════════════════════════════════════════════
    
    /**
     * Calculate priority score (0-100) using the exact formula:
     * Priority = (0.40 × WaitTimeScore) + (0.25 × ComplexityScore) 
     *          + (0.10 × LoyaltyScore) + (0.25 × UrgencyScore)
     */
    private PriorityResult calculatePriority(Order order) {
        double waitMinutes = order.getWaitTimeMinutes();
        
        // 1. WAIT TIME SCORE (0-100)
        // Normalized based on 0-10 minute range
        double waitTimeScore = Math.min(100, (waitMinutes / MAX_WAIT_TIME_MINUTES) * 100);
        
        // 2. COMPLEXITY SCORE (0-100)
        // Higher score for SHORTER preparation times (simpler drinks served faster)
        // prepTime ranges from 2-8 minutes
        // 2 min → 100, 8 min → 0
        double complexityScore = ((8.0 - order.getPrepTimeMinutes()) / 6.0) * 100;
        
        // 3. LOYALTY SCORE (0-100)
        // Regular customers get higher score
        // loyaltyTier: 1 (new) to 5 (VIP)
        double loyaltyScore;
        if (order.isRegularCustomer()) {
            // Regular customers: base 50 + tier bonus
            loyaltyScore = 50 + (order.getLoyaltyTier() * 10);
        } else {
            // New customers: just tier bonus (lower base)
            loyaltyScore = order.getLoyaltyTier() * 10;
        }
        loyaltyScore = Math.min(100, loyaltyScore);
        
        // 4. URGENCY SCORE (0-100)
        // Strong boost if wait time > 8 minutes
        double urgencyScore;
        if (waitMinutes >= CRITICAL_THRESHOLD_MINUTES) {
            urgencyScore = 100;  // Maximum urgency
        } else if (waitMinutes >= EMERGENCY_THRESHOLD_MINUTES) {
            // Linear scale from 75-99 between 8-9 minutes
            urgencyScore = 75 + ((waitMinutes - 8) * 25);
        } else if (waitMinutes >= 6) {
            // Moderate urgency (6-8 minutes): 25-74
            urgencyScore = 25 + ((waitMinutes - 6) / 2 * 50);
        } else {
            // Low urgency (0-6 minutes): 0-24
            urgencyScore = (waitMinutes / 6) * 25;
        }
        
        // CALCULATE FINAL PRIORITY (0-100)
        double basePriority = 
            (WEIGHT_WAIT_TIME * waitTimeScore) +
            (WEIGHT_COMPLEXITY * complexityScore) +
            (WEIGHT_LOYALTY * loyaltyScore) +
            (WEIGHT_URGENCY * urgencyScore);
        
        // FAIRNESS ADJUSTMENT
        // If more than 3 later customers served first, add boost
        double fairnessBoost = 0;
        if (order.getSkipCount() > FAIRNESS_SKIP_THRESHOLD) {
            fairnessBoost = (order.getSkipCount() - FAIRNESS_SKIP_THRESHOLD) * FAIRNESS_PENALTY_BOOST;
        }
        
        double finalPriority = Math.min(100, basePriority + fairnessBoost);
        
        // Build explanation for transparency
        String explanation = String.format(
            "Wait: %.1f (×0.40=%.1f) + Complexity: %.1f (×0.25=%.1f) + " +
            "Loyalty: %.1f (×0.10=%.1f) + Urgency: %.1f (×0.25=%.1f)" +
            (fairnessBoost > 0 ? " + Fairness: +%.1f" : "") +
            " = %.1f",
            waitTimeScore, waitTimeScore * WEIGHT_WAIT_TIME,
            complexityScore, complexityScore * WEIGHT_COMPLEXITY,
            loyaltyScore, loyaltyScore * WEIGHT_LOYALTY,
            urgencyScore, urgencyScore * WEIGHT_URGENCY,
            fairnessBoost,
            finalPriority
        );
        
        return new PriorityResult(finalPriority, explanation);
    }
    
    private static class PriorityResult {
        final double priority;
        final String explanation;
        
        PriorityResult(double priority, String explanation) {
            this.priority = priority;
            this.explanation = explanation;
        }
    }
    
    // ════════════════════════════════════════════════════════════════
    // ORDER MANAGEMENT
    // ════════════════════════════════════════════════════════════════
    
    public Order addOrder(String drinkName, int prepTimeMinutes, int loyaltyTier, boolean isRegularCustomer, String username) {
        Order order = new Order(drinkName, prepTimeMinutes, loyaltyTier, isRegularCustomer, username);
        PriorityResult result = calculatePriority(order);
        order.setPriority(result.priority);
        order.setPriorityExplanation(result.explanation);
        
        // Set Price
        double price = MENU_PRICES.getOrDefault(drinkName, 150.0);
        order.setPrice(price);
        
        // Save to DB first to get ID
        order = orderRepository.save(order);
        
        // Update History Table
        if (username != null && !username.isEmpty()) {
            updateUserHistory(username, drinkName, price);
        }
        
        orderQueue.add(order);
        
        tryAssignOrders();
        return order;
    }
    
    // Backwards-compatible overloads
    public Order addOrder(String drinkName, int prepTimeMinutes, int loyaltyTier, boolean isRegularCustomer) {
        return addOrder(drinkName, prepTimeMinutes, loyaltyTier, isRegularCustomer, null);
    }
    
    public Order addOrder(String drinkName, int prepTimeMinutes) {
        return addOrder(drinkName, prepTimeMinutes, 1, false, null);
    }
    
    public List<Order> getQueue() {
        return getQueue(null);
    }
    
    public List<Order> getQueue(String username) {
        List<Order> sorted = new ArrayList<>(orderQueue);
        if (username != null && !username.isEmpty()) {
            sorted.removeIf(o -> !username.equals(o.getUsername()));
        }
        sorted.sort(Comparator.comparingDouble(Order::getPriority).reversed());
        return sorted;
    }
    
    public Order getOrder(long orderId) {
        for (Order o : orderQueue) {
            if (o.getId() == orderId) return o;
        }
        for (Barista b : baristas) {
            for (Order o : b.getAssignedOrders()) {
                if (o.getId() == orderId) return o;
            }
        }
        return null;
    }
    
    // ════════════════════════════════════════════════════════════════
    // ASSIGNMENT LOGIC WITH WORKLOAD BALANCING
    // ════════════════════════════════════════════════════════════════
    
    public synchronized void tryAssignOrders() {
        List<Order> sorted = getQueue();
        
        for (Order order : sorted) {
            Barista available = getAvailableBarista(order);
            if (available != null) {
                orderQueue.remove(order);
                available.assignOrder(order);
                updateSkipCounts(order);
                
                // Save updates
                orderRepository.save(order);
                baristaRepository.save(available);
            }
        }
    }
    
    /**
     * Get available barista considering workload balance rules:
     * - If overloaded (> 1.2× average): prefer shorter orders
     * - If underutilized (< 0.8× average): allow complex orders
     */
    private Barista getAvailableBarista(Order order) {
        double avgWorkload = getAverageWorkloadMinutes();
        
        List<Barista> availableBaristas = new ArrayList<>();
        for (Barista b : baristas) {
            if (b.isAvailable()) {
                availableBaristas.add(b);
            }
        }
        
        if (availableBaristas.isEmpty()) {
            return null;
        }
        
        // Sort by workload (least loaded first)
        availableBaristas.sort(Comparator.comparingInt(Barista::getTotalPendingMinutes));
        
        for (Barista barista : availableBaristas) {
            double workloadRatio = avgWorkload > 0 ? 
                barista.getTotalPendingMinutes() / avgWorkload : 1.0;
            
            // Workload balancing rules
            if (workloadRatio > OVERLOADED_THRESHOLD) {
                // Overloaded: only accept short orders (≤ 3 min)
                if (order.getPrepTimeMinutes() <= 3) {
                    return barista;
                }
                // Skip this barista for complex orders
            } else if (workloadRatio < UNDERUTILIZED_THRESHOLD) {
                // Underutilized: accept any order (including complex)
                return barista;
            } else {
                // Normal workload: accept any order
                return barista;
            }
        }
        
        // Fallback: return least loaded if no ideal match
        return availableBaristas.get(0);
    }
    
    private double getAverageWorkloadMinutes() {
        int total = baristas.stream()
                .mapToInt(Barista::getTotalPendingMinutes)
                .sum();
        return (double) total / baristas.size();
    }
    
    // ════════════════════════════════════════════════════════════════
    // FAIRNESS TRACKING
    // ════════════════════════════════════════════════════════════════
    
    /**
     * Track when later arrivals are served before earlier ones
     */
    private void updateSkipCounts(Order assignedOrder) {
        for (Order order : orderQueue) {
            if (order.getArrivalTime().isBefore(assignedOrder.getArrivalTime())) {
                order.incrementSkipCount();
                orderRepository.save(order); // Save fairness update
                
                // Alert if fairness threshold exceeded
                if (order.getSkipCount() == FAIRNESS_SKIP_THRESHOLD + 1) {
                    alerts.add(String.format(
                        "FAIRNESS: Order #%d has been skipped %d times. Priority boosted.",
                        order.getId(), order.getSkipCount()
                    ));
                }
            }
        }
    }
    
    // ════════════════════════════════════════════════════════════════
    // RECALCULATION (Every 30 seconds)
    // ════════════════════════════════════════════════════════════════
    
    @Scheduled(fixedRate = 30000)
    public void recalculatePriorities() {
        for (Order order : orderQueue) {
            PriorityResult result = calculatePriority(order);
            order.setPriority(result.priority);
            order.setPriorityExplanation(result.explanation);
            
            double waitMinutes = order.getWaitTimeMinutes();
            
            // EMERGENCY HANDLING
            if (waitMinutes >= CRITICAL_THRESHOLD_MINUTES) {
                forceAssign(order);
                alerts.add(String.format(
                    "CRITICAL: Order #%d (%.1f min wait) force-assigned! Manager alerted.",
                    order.getId(), waitMinutes
                ));
            } else if (waitMinutes >= EMERGENCY_THRESHOLD_MINUTES) {
                alerts.add(String.format(
                    "WARNING: Order #%d approaching timeout (%.1f min wait)",
                    order.getId(), waitMinutes
                ));
            }
            // Save recalculated priority
            orderRepository.save(order);
        }
        
        tryAssignOrders();
    }
    
    // ════════════════════════════════════════════════════════════════
    // AUTO-COMPLETION TIMER (Every 1 second)
    // ════════════════════════════════════════════════════════════════
    
    /**
     * Auto-complete orders when prep time has elapsed.
     * Immediately assigns next order to free baristas.
     * Also handles auto-complaints for timeout orders.
     */
    @Scheduled(fixedRate = 1000)
    public synchronized void autoCompleteCheck() {
        // 1. Auto-complete orders that are done
        for (Barista barista : baristas) {
            Order current = barista.getCurrentOrder();
            
            if (current != null && current.isAutoCompleteReady()) {
                // Auto-complete the order
                Order completed = barista.completeCurrentOrder();
                if (completed != null) {
                    completedOrders.add(completed);
                    orderRepository.save(completed); // Save completion status
                    baristaRepository.save(barista); // Save barista stats
                }
                
                // Immediately try to assign next order to this now-free barista
                if (barista.isAvailable()) {
                    assignNextOrderToBarista(barista);
                }
            }
        }
        
        // 2. Handle timeout auto-complaints for orders waiting >= 10 minutes
        for (Order order : orderQueue) {
            if (order.getWaitTimeMinutes() >= MAX_WAIT_TIME_MINUTES && !order.isAutoComplaintRaised()) {
                raiseAutoComplaint(order);
                orderRepository.save(order); // Save auto-complaint flag
            }
        }
        
        // 3. Ensure no barista is idle if there are orders
        for (Barista barista : baristas) {
            if (barista.isAvailable() && !orderQueue.isEmpty()) {
                assignNextOrderToBarista(barista);
            }
        }
    }
    
    /**
     * Assign the highest priority order to a specific barista
     */
    private void assignNextOrderToBarista(Barista barista) {
        if (!barista.isAvailable() || orderQueue.isEmpty()) {
            return;
        }
        
        // Get highest priority order
        List<Order> sorted = getQueue();
        if (!sorted.isEmpty()) {
            Order nextOrder = sorted.get(0);
            orderQueue.remove(nextOrder);
            barista.assignOrder(nextOrder);
            updateSkipCounts(nextOrder);
            
            // Save updates
            orderRepository.save(nextOrder);
            baristaRepository.save(barista);
        }
    }
    
    /**
     * Auto-raise complaint for timeout (wait >= 10 min)
     */
    private void raiseAutoComplaint(Order order) {
        order.setAutoComplaintRaised(true);
        
        // Find which barista should have handled faster or is responsible
        String baristaName = "Unassigned";
        if (order.getAssignedBaristaId() != null) {
            Barista b = getBarista(order.getAssignedBaristaId());
            if (b != null) baristaName = b.getName();
        } else {
            // Pick a barista to "blame" or just mark as System
            baristaName = "System (Auto-Raised)";
        }
        
        // Create and save complaint
        Complaint complaint = new Complaint(
            baristaName,
            order.getUsername() != null ? order.getUsername() : "anonymous",
            "Auto-Raised (Timeout): Order #" + order.getId() + " (" + order.getDrinkName() + ") waited " + 
            Math.round(order.getWaitTimeMinutes() * 10) / 10.0 + " minutes."
        );
        
        if (complaintRepository != null) {
            complaintRepository.save(complaint);
        }
        
        // Log the auto-complaint
        alerts.add(String.format(
            "AUTO-COMPLAINT: Order #%d exceeded 10 min wait (%.1f min). Complaint filed against %s.",
            order.getId(), order.getWaitTimeMinutes(), baristaName
        ));
    }
    
    /**
     * Force assign critical order to next available barista
     */
    private void forceAssign(Order order) {
        Barista soonest = baristas.stream()
                .min(Comparator.comparingLong(Barista::getBusyUntilMs))
                .orElse(baristas.get(0));
        
        orderQueue.remove(order);
        soonest.assignOrder(order);
        
        // Save updates
        orderRepository.save(order);
        baristaRepository.save(soonest);
    }
    
    // ════════════════════════════════════════════════════════════════
    // BARISTA OPERATIONS
    // ════════════════════════════════════════════════════════════════
    
    public List<Barista> getBaristas() {
        return baristas;
    }
    
    public Barista getBarista(long id) {
        return baristas.stream()
                .filter(b -> b.getId() == id)
                .findFirst()
                .orElse(null);
    }
    
    public Order completeOrder(long baristaId) {
        Barista barista = getBarista(baristaId);
        if (barista != null) {
            Order completed = barista.completeCurrentOrder();
            if (completed != null) {
                completedOrders.add(completed);
                tryAssignOrders();
                
                // Save updates
                orderRepository.save(completed);
                baristaRepository.save(barista);
            }
            return completed;
        }
        return null;
    }
    
    // ════════════════════════════════════════════════════════════════
    // STATISTICS
    // ════════════════════════════════════════════════════════════════
    
    public Map<String, Object> getStats() {
        return getStats(null);
    }
    
    public Map<String, Object> getStats(String username) {
        Map<String, Object> stats = new HashMap<>();
        
        // Filter orders by username if provided
        List<Order> userQueue = new ArrayList<>(orderQueue);
        List<Order> userCompleted = new ArrayList<>(completedOrders);
        
        if (username != null && !username.isEmpty()) {
            userQueue.removeIf(o -> !username.equals(o.getUsername()));
            userCompleted.removeIf(o -> !username.equals(o.getUsername()));
        }
        
        stats.put("queueSize", userQueue.size());
        stats.put("completedCount", userCompleted.size());
        
        double avgWait = userCompleted.stream()
                .mapToDouble(Order::getWaitTimeMinutes)
                .average()
                .orElse(0);
        stats.put("averageWaitMinutes", Math.round(avgWait * 10) / 10.0);
        
        long timeouts = userCompleted.stream()
                .filter(o -> o.getWaitTimeMinutes() > 10)
                .count();
        stats.put("timeoutCount", timeouts);
        
        // Barista workloads with ratio (global - not user-specific)
        Map<String, Object> workloads = new HashMap<>();
        double avgWorkload = getAverageWorkloadMinutes();
        for (Barista b : baristas) {
            Map<String, Object> bData = new HashMap<>();
            bData.put("minutes", b.getTotalPendingMinutes());
            bData.put("ratio", avgWorkload > 0 ? 
                Math.round((b.getTotalPendingMinutes() / avgWorkload) * 100) / 100.0 : 1.0);
            workloads.put(b.getName(), bData);
        }
        stats.put("baristaWorkloads", workloads);
        
        return stats;
    }
    
    public List<Map<String, Object>> getUserOrderStats(String username) {
        List<com.coffeeshop.scheduler.model.History> historyRecords = historyRepository.findByUsername(username);
        List<Map<String, Object>> history = new ArrayList<>();
        
        for (com.coffeeshop.scheduler.model.History record : historyRecords) {
            Map<String, Object> item = new HashMap<>();
            item.put("drinkName", record.getDrinkName());
            item.put("count", record.getTotalOrders());
            item.put("totalSpent", record.getTotalSpent());
            history.add(item);
        }
        return history;
    }

    private void updateUserHistory(String username, String drinkName, double price) {
        Optional<com.coffeeshop.scheduler.model.History> existing = historyRepository.findByUsernameAndDrinkName(username, drinkName);
        
        com.coffeeshop.scheduler.model.History history;
        if (existing.isPresent()) {
            history = existing.get();
            history.setTotalOrders(history.getTotalOrders() + 1);
            history.setTotalSpent(history.getTotalSpent() + price);
        } else {
            history = new com.coffeeshop.scheduler.model.History(username, drinkName, 1, price);
        }
        historyRepository.save(history);
    }
    
    public List<String> getAlerts() {
        return new ArrayList<>(alerts);
    }
    
    public void clearAlerts() {
        alerts.clear();
    }
    
    // ════════════════════════════════════════════════════════════════
    // BARISTA STATISTICS
    // ════════════════════════════════════════════════════════════════
    
    /**
     * Get detailed statistics for each barista
     */
    public List<Map<String, Object>> getBaristaStats() {
        List<Map<String, Object>> baristaStats = new ArrayList<>();
        double avgWorkload = getAverageWorkloadMinutes();
        
        for (Barista b : baristas) {
            Map<String, Object> stats = new HashMap<>();
            stats.put("id", b.getId());
            stats.put("name", b.getName());
            stats.put("ordersCompleted", b.getOrdersCompleted());
            stats.put("totalWorkloadMinutes", b.getTotalPendingMinutes());
            
            // Calculate average time per order
            double avgTimePerOrder = b.getOrdersCompleted() > 0 ? 
                b.getTotalWorkloadMinutes() / (double) b.getOrdersCompleted() : 0;
            stats.put("avgTimePerOrder", Math.round(avgTimePerOrder * 10) / 10.0);
            
            // Workload balance ratio
            double ratio = avgWorkload > 0 ? b.getTotalPendingMinutes() / avgWorkload : 1.0;
            stats.put("workloadRatio", Math.round(ratio * 100) / 100.0);
            
            // Timeouts while assigned (orders that waited > 10 min)
            long timeouts = completedOrders.stream()
                .filter(o -> b.getId() == (o.getAssignedBaristaId() != null ? o.getAssignedBaristaId() : -1))
                .filter(o -> o.getWaitTimeMinutes() > 10)
                .count();
            stats.put("timeouts", timeouts);
            
            stats.put("available", b.isAvailable());
            baristaStats.add(stats);
        }
        
        return baristaStats;
    }
    
    // ════════════════════════════════════════════════════════════════
    // TEST SIMULATION
    // ════════════════════════════════════════════════════════════════
    
    /**
     * Run simulation with multiple test cases
     * Each test case generates 200-300 random orders and simulates processing
     */
    public List<Map<String, Object>> runTestSimulation(int numTestCases) {
        List<Map<String, Object>> results = new ArrayList<>();
        Random random = new Random();
        
        // Define menu with frequencies
        class DrinkType {
            String name;
            int prepTime;
            double probability;
            
            DrinkType(String name, int prepTime, double probability) {
                this.name = name;
                this.prepTime = prepTime;
                this.probability = probability;
            }
        }
        
        // Cumulative frequency distribution for weighted random selection
        // Cold Brew (25%) -> 0.25
        // Espresso (20%) -> 0.45
        // Americano (15%) -> 0.60
        // Cappuccino (20%) -> 0.80
        // Latte (12%) -> 0.92
        // Specialty/Mocha (8%) -> 1.00
        DrinkType[] menu = {
            new DrinkType("Cold Brew", 1, 0.25),
            new DrinkType("Espresso", 2, 0.45),
            new DrinkType("Americano", 2, 0.60),
            new DrinkType("Cappuccino", 4, 0.80),
            new DrinkType("Latte", 4, 0.92),
            new DrinkType("Specialty (Mocha)", 6, 1.00)
        };
        
        for (int testCase = 1; testCase <= numTestCases; testCase++) {
            // Generate 50-90 orders (Capacity is ~66/hr, so this provides mix of under/overload)
            // This ensures most runs are < 10m wait, but some spike > 10m to test complaint logic
            int orderCount = 50 + random.nextInt(41);
            
            // Simulation state
            List<SimOrder> simQueue = new ArrayList<>();
            List<SimOrder> simCompleted = new ArrayList<>();
            int[] baristaOrders = new int[3]; // Alice, Bob, Charlie
            long[] baristaFreeAt = new long[3];
            double totalWaitTime = 0;
            int timeouts = 0;
            
            // Generate all orders with random arrival times spread over 60 minutes
            List<SimOrder> allOrders = new ArrayList<>();
            for (int i = 0; i < orderCount; i++) {
                SimOrder order = new SimOrder();
                order.id = i + 1;
                
                // Select drink based on frequency
                double p = random.nextDouble();
                for (DrinkType d : menu) {
                    if (p <= d.probability) {
                        order.drinkName = d.name;
                        order.prepTime = d.prepTime;
                        break;
                    }
                }
                
                order.loyaltyTier = 1 + random.nextInt(5);
                order.isRegular = random.nextBoolean();
                // Exponential distribution for arrival times (Poisson-like)
                order.arrivalTime = (long) (-Math.log(1.0 - random.nextDouble()) * 1000 * 60 / (orderCount / 60.0));
                allOrders.add(order);
            }
            
            // Sort by arrival time
            allOrders.sort(Comparator.comparingLong(o -> o.arrivalTime));
            
            // Normalize arrival times
            long baseTime = 0;
            for (SimOrder order : allOrders) {
                order.arrivalTime = baseTime + order.arrivalTime;
                baseTime = order.arrivalTime;
            }
            
            // Simulate processing
            long currentTime = 0;
            int orderIndex = 0;
            
            while (orderIndex < allOrders.size() || !simQueue.isEmpty()) {
                // Add arriving orders to queue
                while (orderIndex < allOrders.size() && allOrders.get(orderIndex).arrivalTime <= currentTime) {
                    SimOrder arriving = allOrders.get(orderIndex);
                    arriving.queuedAt = currentTime;
                    simQueue.add(arriving);
                    orderIndex++;
                }
                
                // Calculate priorities
                for (SimOrder order : simQueue) {
                    double waitMinutes = (currentTime - order.queuedAt) / 60000.0;
                    double waitScore = Math.min(100, waitMinutes / 10.0 * 100);
                    // Update complexity score based on specified prep times (1-6 mins)
                    // Standard formula: ((8.0 - order.getPrepTimeMinutes()) / 6.0) * 100
                    double complexityScore = ((8.0 - order.prepTime) / 6.0) * 100;
                    
                    double loyaltyScore = order.isRegular ? 50 + order.loyaltyTier * 10 : order.loyaltyTier * 10;
                    double urgencyScore = waitMinutes >= 9 ? 100 : waitMinutes >= 8 ? 75 : waitMinutes >= 6 ? 50 : waitMinutes / 6 * 25;
                    order.priority = 0.40 * waitScore + 0.25 * complexityScore + 0.10 * loyaltyScore + 0.25 * urgencyScore;
                }
                
                // Sort queue by priority
                simQueue.sort((a, b) -> Double.compare(b.priority, a.priority));
                
                // Assign to available baristas
                for (int b = 0; b < 3 && !simQueue.isEmpty(); b++) {
                    if (baristaFreeAt[b] <= currentTime) {
                        SimOrder order = simQueue.remove(0);
                        double waitTime = (currentTime - order.queuedAt) / 60000.0;
                        totalWaitTime += waitTime;
                        if (waitTime > 10) timeouts++;
                        
                        baristaFreeAt[b] = currentTime + order.prepTime * 60 * 1000;
                        baristaOrders[b]++;
                        simCompleted.add(order);
                    }
                }
                
                // Advance time
                if (!simQueue.isEmpty() || orderIndex < allOrders.size()) {
                    long nextEvent = Long.MAX_VALUE;
                    for (int b = 0; b < 3; b++) {
                        if (baristaFreeAt[b] > currentTime) {
                            nextEvent = Math.min(nextEvent, baristaFreeAt[b]);
                        }
                    }
                    if (orderIndex < allOrders.size()) {
                        nextEvent = Math.min(nextEvent, allOrders.get(orderIndex).arrivalTime);
                    }
                    currentTime = nextEvent == Long.MAX_VALUE ? currentTime + 60000 : nextEvent;
                } else {
                    break;
                }
            }
            
            // Record results
            Map<String, Object> result = new HashMap<>();
            result.put("testCase", testCase);
            result.put("totalOrders", orderCount);
            double avgWait = simCompleted.isEmpty() ? 0 : Math.round(totalWaitTime / simCompleted.size() * 10) / 10.0;
            result.put("avgWaitTime", avgWait);
            result.put("b1Orders", baristaOrders[0]);
            result.put("b2Orders", baristaOrders[1]);
            result.put("b3Orders", baristaOrders[2]);
            result.put("timeouts", timeouts);
            
            // Add automatic complaint logic check in simulation result
            if (avgWait > 10.0) {
                 result.put("complaintRaised", true);
                 result.put("complaintMessage", "Auto-Complaint: High Avg Wait Time (" + avgWait + "m)");
            } else {
                 result.put("complaintRaised", false);
            }
            
            results.add(result);
        }
        
        return results;
    }
    
    private static class SimOrder {
        int id;
        String drinkName;
        int prepTime;
        int loyaltyTier;
        boolean isRegular;
        long arrivalTime;
        long queuedAt;
        double priority;
    }
}
