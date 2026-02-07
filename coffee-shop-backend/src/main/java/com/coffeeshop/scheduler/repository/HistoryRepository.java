package com.coffeeshop.scheduler.repository;

import com.coffeeshop.scheduler.model.History;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface HistoryRepository extends JpaRepository<History, Long> {
    Optional<History> findByUsernameAndDrinkName(String username, String drinkName);
    List<History> findByUsername(String username);
}
