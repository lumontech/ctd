package it.lumontech.ctd.shipping;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GridLayoutRepository extends JpaRepository<GridLayout, UUID> {
    Optional<GridLayout> findByGrid(String grid);
}
