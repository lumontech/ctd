package it.lumontech.ctd.shipping;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShipmentRepository extends JpaRepository<Shipment, UUID>, JpaSpecificationExecutor<Shipment> {
    Optional<Shipment> findByReference(String reference);
    Optional<Shipment> findByChannelIdAndExternalId(UUID channelId, String externalId);
    Optional<Shipment> findFirstByExternalIdAndChannelIsNull(String externalId);
    long countByStatus(ShipmentStatus status);
    long countByCreatedAtAfter(Instant since);

    @Query(value = "select nextval('amm.shipment_seq')", nativeQuery = true)
    long nextSequence();

    @Query("select s.status, count(s) from Shipment s group by s.status")
    List<Object[]> countByStatusGrouped();
}
