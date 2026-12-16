package com.campus.d.space.service;

import com.campus.common.exception.ApiException;
import com.campus.d.space.domain.ResourceStatus;
import java.util.Optional;
import org.springframework.http.HttpStatus;

/** D-S-007/008。seatId 为空表示整个空间。联动协议未确认前不提供生产适配器。 */
public interface SpaceReservationPort {

    enum Decision { READY, ACTIVE_RESERVATIONS }

    // READY 要求 M1 已确认本次变更可继续。不得仅凭一次无预约查询推断并发安全。
    Decision coordinate(long roomId, Long seatId, ResourceStatus before, ResourceStatus target);

    static void requireReady(Optional<SpaceReservationPort> port, long roomId, Long seatId,
            ResourceStatus before, ResourceStatus target) {
        SpaceReservationPort reservations = port.orElseThrow(SpaceReservationPort::unavailable);
        Decision decision;
        try {
            decision = reservations.coordinate(roomId, seatId, before, target);
        } catch (RuntimeException ex) {
            throw unavailable();
        }
        if (target == ResourceStatus.RETIRED && decision == Decision.ACTIVE_RESERVATIONS) {
            throw ApiException.conflict(seatId == null ? "ROOM_HAS_ACTIVE_RESERVATIONS" : "SEAT_HAS_ACTIVE_RESERVATIONS",
                    "仍存在未结束预约，请先处理后再注销");
        }
        if (decision != Decision.READY) {
            throw unavailable();
        }
    }

    static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "M1_UNAVAILABLE", "预约联动不可用，变更未提交");
    }
}
