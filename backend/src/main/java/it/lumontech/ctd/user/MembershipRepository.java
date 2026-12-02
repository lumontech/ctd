package it.lumontech.ctd.user;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    @EntityGraph(attributePaths = "tenant")
    List<Membership> findByUserIdOrderByTenantNameAsc(UUID userId);

    @EntityGraph(attributePaths = {"tenant", "user"})
    Optional<Membership> findByUserIdAndTenantId(UUID userId, UUID tenantId);

    @EntityGraph(attributePaths = "user")
    List<Membership> findByTenantIdOrderByUserFullNameAsc(UUID tenantId);

    long countByTenantIdAndRole(UUID tenantId, TenantRole role);
}
