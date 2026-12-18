package com.example.coffeeshop.menu.repository;

import com.example.coffeeshop.menu.domain.ComboOfferEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ComboOfferRepository extends JpaRepository<ComboOfferEntity, String> {

    List<ComboOfferEntity> findByActiveTrueOrderBySortOrderAscIdAsc();
}
