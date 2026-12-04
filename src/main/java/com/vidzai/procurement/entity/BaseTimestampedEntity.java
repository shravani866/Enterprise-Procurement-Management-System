package com.vidzai.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Instant;

@MappedSuperclass
public abstract class BaseTimestampedEntity extends BaseCreatedEntity {

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    @PrePersist
    protected void onCreate() {
        super.onCreate();
        if (this.updatedAt == null) {
            this.updatedAt = getCreatedAt();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
