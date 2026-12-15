package com.campus.d.notifyaudit;

import com.campus.d.notifyaudit.NotifyContracts.Source;

/** Implemented by the originating module for its manual retry decisions. */
public interface NotificationRelevance {
    Source source();
    boolean stillNeeded(String businessId, String notificationType, long receiverId);
}
