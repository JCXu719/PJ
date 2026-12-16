package com.campus.m3;

import static com.campus.d.notifyaudit.NotifyContracts.Source;
import static com.campus.m3.RepairContracts.Status;
import static com.campus.m3.RepairStore.*;

import com.campus.common.exception.ApiException;
import com.campus.d.notifyaudit.NotificationRelevance;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class RepairNotificationRelevance implements NotificationRelevance {
    private final RepairStore store;
    private final RepairService service;

    RepairNotificationRelevance(RepairStore store, RepairService service) {
        this.store = store;
        this.service = service;
    }

    @Override
    public Source source() {
        return Source.M3;
    }

    @Override
    public boolean stillNeeded(String businessId, String type, long recipient) {
        Order order;
        try {
            order = store.order(Long.parseLong(businessId), false);
        } catch (ApiException | NumberFormatException error) {
            return false;
        }
        return switch (type) {
            case "CREATE" -> order.status() == Status.PENDING_DISPATCH && service.admins(order.roomId()).contains(recipient);
            case "ASSIGN", "REASSIGN" -> List.of(Status.ASSIGNED, Status.STARTING, Status.PROCESSING).contains(order.status())
                    && java.util.Objects.equals(order.assigneeId(), recipient);
            case "SUBMIT_RESULT", "CHANGE_ACCEPTOR" -> order.status() == Status.PENDING_ACCEPTANCE && order.acceptorId() == recipient;
            case "REWORK" -> order.status() == Status.PROCESSING && java.util.Objects.equals(order.assigneeId(), recipient);
            case "ACCEPT" -> order.status() == Status.COMPLETED && order.reporterId() == recipient;
            case "CANCEL" -> order.status() == Status.CANCELLED && (order.reporterId() == recipient
                    || java.util.Objects.equals(order.assigneeId(), recipient));
            case "ESCALATE" -> order.deadline() != null && order.deadline().isBefore(now()) && service.admins(order.roomId()).contains(recipient);
            case "RESOURCE_SYNC" -> "FAILED".equals(order.resourceStatus()) && service.admins(order.roomId()).contains(recipient);
            default -> false;
        };
    }

}
