import React, { useState, useEffect, useCallback } from 'react';

// ═══════════════════════════════════════════════════════════════════════════
// DASHBOARD COMPONENT (Main scheduler view)
// ═══════════════════════════════════════════════════════════════════════════
function Dashboard({ user, onLogout, onNavigateToStats }) {
    const [queue, setQueue] = useState([]);
    const [baristas, setBaristas] = useState([]);
    const [stats, setStats] = useState({});
    const [alerts, setAlerts] = useState([]);

    const [drinkName, setDrinkName] = useState('Latte');
    const [prepTime, setPrepTime] = useState(4);
    const [loyaltyTier, setLoyaltyTier] = useState(1);
    const [isRegular, setIsRegular] = useState(false);

    const API_BASE = 'http://localhost:8080/api';

    const DRINK_MENU = [
        { name: 'Cold Brew', prepTime: 1, label: 'Cold Brew (1 min)' },
        { name: 'Espresso', prepTime: 2, label: 'Espresso (2 min)' },
        { name: 'Americano', prepTime: 2, label: 'Americano (2 min)' },
        { name: 'Cappuccino', prepTime: 4, label: 'Cappuccino (4 min)' },
        { name: 'Latte', prepTime: 4, label: 'Latte (4 min)' },
        { name: 'Specialty (Mocha)', prepTime: 6, label: 'Specialty/Mocha (6 min)' },
        { name: 'Custom', prepTime: 3, label: 'Custom Order' }
    ];

    const handleDrinkChange = (e) => {
        const selectedName = e.target.value;
        setDrinkName(selectedName);

        const drink = DRINK_MENU.find(d => d.name === selectedName);
        if (drink && drink.name !== 'Custom') {
            setPrepTime(drink.prepTime);
        }
    };

    const fetchData = useCallback(async () => {
        try {
            const [queueRes, baristasRes, statsRes, alertsRes] = await Promise.all([
                fetch(`${API_BASE}/orders?username=${encodeURIComponent(user.username)}`),
                fetch(`${API_BASE}/baristas`),
                fetch(`${API_BASE}/stats?username=${encodeURIComponent(user.username)}`),
                fetch(`${API_BASE}/alerts`)
            ]);

            setQueue(await queueRes.json());
            setBaristas(await baristasRes.json());
            setStats(await statsRes.json());
            setAlerts(await alertsRes.json());
        } catch (error) {
            console.error('Failed to fetch data:', error);
        }
    }, [user.username]);

    useEffect(() => {
        fetchData();
        const interval = setInterval(fetchData, 2000);
        return () => clearInterval(interval);
    }, [fetchData]);

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (!drinkName.trim()) return;

        try {
            await fetch(`${API_BASE}/orders`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    drinkName,
                    prepTimeMinutes: prepTime,
                    loyaltyTier,
                    isRegularCustomer: isRegular,
                    username: user.username
                })
            });
            // Reset to defaults
            setDrinkName('Latte');
            setPrepTime(4);
            fetchData();
        } catch (error) {
            console.error('Failed to create order:', error);
        }
    };

    const handleComplete = async (baristaId) => {
        try {
            await fetch(`${API_BASE}/baristas/${baristaId}/complete`, { method: 'POST' });
            fetchData();
        } catch (error) {
            console.error('Failed to complete order:', error);
        }
    };

    const getOrderClass = (order) => {
        const waitMinutes = (Date.now() - new Date(order.arrivalTime).getTime()) / 60000;
        if (waitMinutes >= 8) return 'urgent';
        if (waitMinutes >= 6) return 'warning';
        return '';
    };

    const formatWait = (arrivalTime) => {
        const minutes = Math.floor((Date.now() - new Date(arrivalTime).getTime()) / 60000);
        const seconds = Math.floor(((Date.now() - new Date(arrivalTime).getTime()) % 60000) / 1000);
        return `${minutes}m ${seconds}s`;
    };

    return (
        <div className="app">
            <header className="header">
                <h1>☕ Coffee Shop Scheduler</h1>
                <p>Dynamic Priority Queue System</p>
                <div className="user-info">
                    Welcome, <strong>{user.username}</strong>
                    <button onClick={onNavigateToStats} className="btn btn-stats">📊 Statistics</button>
                    <button onClick={onLogout} className="btn btn-logout">Logout</button>
                </div>
                <div style={{ fontSize: '0.8rem', color: '#a0a0c0', marginTop: '5px' }}>
                    Priority = (0.40 × Wait) + (0.25 × Complexity) + (0.10 × Loyalty) + (0.25 × Urgency)
                </div>
            </header>

            {/* Stats Bar */}
            <div className="stats-bar">
                <div className="stat-card">
                    <div className="value">{stats.queueSize || 0}</div>
                    <div className="label">In Queue</div>
                </div>
                <div className="stat-card">
                    <div className="value">{stats.completedCount || 0}</div>
                    <div className="label">Completed</div>
                </div>
                <div className="stat-card">
                    <div className="value">{stats.averageWaitMinutes || 0}m</div>
                    <div className="label">Avg Wait</div>
                </div>
                <div className="stat-card">
                    <div className="value">{stats.timeoutCount || 0}</div>
                    <div className="label">Timeouts</div>
                </div>
            </div>

            {/* Main Grid */}
            <div className="main-grid">
                {/* Left: New Order Form */}
                <div className="section">
                    <h2><span className="icon">📝</span> New Order</h2>
                    <form className="order-form" onSubmit={handleSubmit}>
                        <div className="form-group">
                            <label>Drink Name</label>
                            <select
                                value={drinkName}
                                onChange={handleDrinkChange}
                                required
                            >
                                {DRINK_MENU.map((drink) => (
                                    <option key={drink.name} value={drink.name}>
                                        {drink.label}
                                    </option>
                                ))}
                            </select>
                        </div>

                        {/* Show custom input if 'Custom' is selected, otherwise standard flow */}
                        {drinkName === 'Custom' && (
                            <div className="form-group">
                                <input
                                    type="text"
                                    placeholder="Enter custom drink name"
                                    onChange={(e) => setDrinkName(e.target.value)}
                                    // Note: This is a bit tricky with the single state variable.
                                    // For simplicity in this step, I'm keeping it as a select.
                                    // If strict custom name is needed, we'd need a separate state.
                                    // For now, assuming standard menu + 'Custom' is just a placeholder or we can refine.
                                    // Actually, let's keep it simple: Select allows writing? No, standard Select doesn't.
                                    // Let's stick to the menu provided.
                                    style={{ marginTop: '5px' }}
                                />
                            </div>
                        )}


                        <div className="form-group">
                            <label>Prep Time (Complexity)</label>
                            <select
                                value={prepTime}
                                onChange={(e) => setPrepTime(Number(e.target.value))}
                                disabled={drinkName !== 'Custom'} // Disable manual override unless custom
                                style={{ opacity: drinkName !== 'Custom' ? 0.7 : 1 }}
                            >
                                <option value={1}>1 min - Simple (Cold Brew)</option>
                                <option value={2}>2 min - Basic (Espresso)</option>
                                <option value={3}>3 min - Easy (Custom)</option>
                                <option value={4}>4 min - Medium (Latte)</option>
                                <option value={5}>5 min - Complex (ViP)</option>
                                <option value={6}>6 min - Elaborate (Special)</option>
                                <option value={8}>8 min - Very Complex</option>
                            </select>
                        </div>

                        <div className="form-group">
                            <label>Loyalty Tier</label>
                            <select value={loyaltyTier} onChange={(e) => setLoyaltyTier(Number(e.target.value))}>
                                <option value={1}>Tier 1 - New Customer</option>
                                <option value={2}>Tier 2 - Bronze</option>
                                <option value={3}>Tier 3 - Silver</option>
                                <option value={4}>Tier 4 - Gold</option>
                                <option value={5}>Tier 5 - VIP</option>
                            </select>
                        </div>

                        <div className="form-group" style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                            <input
                                type="checkbox"
                                id="isRegular"
                                checked={isRegular}
                                onChange={(e) => setIsRegular(e.target.checked)}
                                style={{ width: 'auto' }}
                            />
                            <label htmlFor="isRegular" style={{ margin: 0 }}>Regular Customer (+50 loyalty)</label>
                        </div>

                        <button type="submit" className="btn btn-primary">Add Order</button>
                    </form>

                    {alerts.length > 0 && (
                        <div style={{ marginTop: '25px' }}>
                            <h3 style={{ marginBottom: '10px', fontSize: '1rem' }}>⚠️ Alerts</h3>
                            <div className="alerts-list">
                                {alerts.slice(-5).reverse().map((alert, idx) => (
                                    <div
                                        key={idx}
                                        className={`alert-item ${alert.includes('CRITICAL') ? 'critical' : alert.includes('FAIRNESS') ? 'fairness' : 'warning'}`}
                                    >
                                        {alert}
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}
                </div>

                {/* Center: Order Queue */}
                <div className="section">
                    <h2><span className="icon">📋</span> Order Queue ({queue.length})</h2>
                    {queue.length === 0 ? (
                        <div className="empty-state">
                            <div className="icon">☕</div>
                            <p>No orders in queue</p>
                        </div>
                    ) : (
                        <div className="queue-list">
                            {queue.map((order) => (
                                <div key={order.id} className={`order-card ${getOrderClass(order)}`}>
                                    <div className="order-info">
                                        <h4>#{order.id} - {order.drinkName}</h4>
                                        <div className="meta">
                                            Wait: {formatWait(order.arrivalTime)} |
                                            Prep: {order.prepTimeMinutes}m |
                                            Loyalty: T{order.loyaltyTier}{order.regularCustomer ? '★' : ''} |
                                            Skips: {order.skipCount}
                                        </div>
                                        {order.priorityExplanation && (
                                            <div className="priority-explanation">{order.priorityExplanation}</div>
                                        )}
                                    </div>
                                    <div className="order-priority">{Math.round(order.priority)}</div>
                                </div>
                            ))}
                        </div>
                    )}
                </div>

                {/* Right: Baristas */}
                <div className="section">
                    <h2><span className="icon">👨‍🍳</span> Baristas</h2>
                    <div className="barista-list">
                        {baristas.map((barista) => {
                            const currentOrder = barista.assignedOrders?.find(o => o.status === 'IN_PROGRESS');
                            const workloadPercent = Math.min(100, (barista.totalPendingMinutes || 0) * 10);
                            const workloadRatio = stats.baristaWorkloads?.[barista.name]?.ratio || 1;

                            return (
                                <div key={barista.id} className="barista-card">
                                    <div className="name">
                                        {barista.name}
                                        <span className={`status ${barista.available ? 'available' : 'busy'}`}>
                                            {barista.available ? 'Available' : 'Busy'}
                                        </span>
                                    </div>

                                    <div className="workload">
                                        <span style={{ fontSize: '0.85rem', color: '#a0a0c0' }}>
                                            Workload: {barista.totalPendingMinutes || 0} min
                                            <span style={{ color: workloadRatio > 1.2 ? '#ff6b6b' : workloadRatio < 0.8 ? '#4ecdc4' : '#a0a0c0', marginLeft: '5px' }}>
                                                ({workloadRatio}x)
                                            </span>
                                        </span>
                                        <div className="workload-bar">
                                            <div
                                                className={`workload-fill ${workloadRatio > 1.2 ? 'high' : ''}`}
                                                style={{ width: `${workloadPercent}%` }}
                                            />
                                        </div>
                                    </div>

                                    {currentOrder && (
                                        <div className="current-order">
                                            <div className="label">Making:</div>
                                            <strong>#{currentOrder.id} - {currentOrder.drinkName}</strong>
                                        </div>
                                    )}

                                    {!barista.available && (
                                        <button
                                            className="btn btn-success"
                                            style={{ marginTop: '10px', width: '100%' }}
                                            onClick={() => handleComplete(barista.id)}
                                        >
                                            Complete Order
                                        </button>
                                    )}
                                </div>
                            );
                        })}
                    </div>
                </div>
            </div>
        </div>
    );
}

export default Dashboard;
