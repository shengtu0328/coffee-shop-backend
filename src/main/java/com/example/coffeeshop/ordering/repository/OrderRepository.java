package com.example.coffeeshop.ordering.repository;

import com.example.coffeeshop.ordering.domain.OrderEntity;
import com.example.coffeeshop.ordering.domain.OrderStatus;
import java.util.List;
import java.util.Optional;
import javax.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<OrderEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select orderEntity from OrderEntity orderEntity where orderEntity.id = :id")
    Optional<OrderEntity> findByIdForUpdate(@Param("id") String id);

    @EntityGraph(attributePaths = {"lines"})
    @Query("select orderEntity from OrderEntity orderEntity where orderEntity.id = :id")
    Optional<OrderEntity> findDetailedById(@Param("id") String id);

    @EntityGraph(attributePaths = {"lines"})
    List<OrderEntity> findByStatusOrderByPaidAtAscOrderNumberAsc(OrderStatus status);
}
