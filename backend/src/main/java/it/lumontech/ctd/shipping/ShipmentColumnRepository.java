package it.lumontech.ctd.shipping;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShipmentColumnRepository extends JpaRepository<ShipmentColumn, UUID> {
    List<ShipmentColumn> findAllByOrderByCreatedAtAsc();
    boolean existsByKey(String key);
}
