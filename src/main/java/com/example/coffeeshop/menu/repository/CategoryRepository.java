package com.example.coffeeshop.menu.repository;

import com.example.coffeeshop.menu.domain.CategoryEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<CategoryEntity, String> {

    List<CategoryEntity> findAllByOrderBySortOrderAscIdAsc();
}
