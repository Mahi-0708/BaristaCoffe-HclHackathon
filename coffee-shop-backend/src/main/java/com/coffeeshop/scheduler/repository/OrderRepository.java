package com.coffeeshop.scheduler.repository;

import com.coffeeshop.scheduler.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findByStatus(Order.OrderStatus status);
    List<Order> findByUsername(String username);

    @org.springframework.data.jpa.repository.Query("SELECT o.drinkName, COUNT(o), SUM(o.price) FROM Order o WHERE o.username = :username GROUP BY o.drinkName")
    List<Object[]> findUserOrderStats(@org.springframework.data.repository.query.Param("username") String username);
}
