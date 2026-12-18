package com.example.coffeeshop.menu.repository;

import com.example.coffeeshop.menu.domain.MenuItemEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuItemRepository extends JpaRepository<MenuItemEntity, String> {

    List<MenuItemEntity> findAllByOrderBySortOrderAscIdAsc();

    @Modifying(flushAutomatically = true)
    @Query("update MenuItemEntity item set item.availableStock = item.availableStock - :quantity "
            + "where item.id = :itemId and item.availableStock >= :quantity")
    int decrementStock(@Param("itemId") String itemId, @Param("quantity") int quantity);
}
