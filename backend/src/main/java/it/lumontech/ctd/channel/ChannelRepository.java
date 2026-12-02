package it.lumontech.ctd.channel;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChannelRepository extends JpaRepository<Channel, UUID> {
    List<Channel> findAllByOrderByKindAscNameAsc();
    List<Channel> findByKindOrderByNameAsc(ChannelKind kind);
    List<Channel> findByKindAndActiveTrue(ChannelKind kind);
    boolean existsByKind(ChannelKind kind);
}
