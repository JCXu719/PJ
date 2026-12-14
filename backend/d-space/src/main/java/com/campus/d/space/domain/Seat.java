package com.campus.d.space.domain;

import java.time.LocalDateTime;

public class Seat {

    private Long id;
    private Long roomId;
    private String seatNo;
    private Boolean hasFixedSocket;
    private Boolean hasTrackSocket;
    private ResourceStatus status;
    private String statusReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getRoomId() {
        return roomId;
    }

    public void setRoomId(Long roomId) {
        this.roomId = roomId;
    }

    public String getSeatNo() {
        return seatNo;
    }

    public void setSeatNo(String seatNo) {
        this.seatNo = seatNo;
    }

    public Boolean getHasFixedSocket() {
        return hasFixedSocket;
    }

    public void setHasFixedSocket(Boolean hasFixedSocket) {
        this.hasFixedSocket = hasFixedSocket;
    }

    public Boolean getHasTrackSocket() {
        return hasTrackSocket;
    }

    public void setHasTrackSocket(Boolean hasTrackSocket) {
        this.hasTrackSocket = hasTrackSocket;
    }

    public ResourceStatus getStatus() {
        return status;
    }

    public void setStatus(ResourceStatus status) {
        this.status = status;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public void setStatusReason(String statusReason) {
        this.statusReason = statusReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
