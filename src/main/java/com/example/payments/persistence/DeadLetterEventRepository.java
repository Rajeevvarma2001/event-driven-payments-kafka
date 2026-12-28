package com.example.payments.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeadLetterEventRepository extends JpaRepository<DeadLetterEventEntity, UUID> {

    boolean existsBySourceTopicAndPartitionIdAndRecordOffset(String sourceTopic, int partitionId, long recordOffset);

    List<DeadLetterEventEntity> findTop50ByOrderByFailedAtDesc();
}
