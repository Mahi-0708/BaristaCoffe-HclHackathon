package com.coffeeshop.scheduler.model;

import jakarta.persistence.*;



@Entity
@Table(name = "history")
public class History {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String username;
    private String drinkName;
    private Integer totalOrders;
    private Double totalSpent;

    public History() {
    }

    public History(String username, String drinkName, Integer totalOrders, Double totalSpent) {
        this.username = username;
        this.drinkName = drinkName;
        this.totalOrders = totalOrders;
        this.totalSpent = totalSpent;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getDrinkName() { return drinkName; }
    public void setDrinkName(String drinkName) { this.drinkName = drinkName; }

    public Integer getTotalOrders() { return totalOrders; }
    public void setTotalOrders(Integer totalOrders) { this.totalOrders = totalOrders; }

    public Double getTotalSpent() { return totalSpent; }
    public void setTotalSpent(Double totalSpent) { this.totalSpent = totalSpent; }
}
