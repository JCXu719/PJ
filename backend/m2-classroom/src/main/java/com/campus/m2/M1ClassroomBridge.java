package com.campus.m2;

import com.campus.common.exception.ApiException;
import com.campus.d.space.service.ClassroomDirectory;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

/** Optional Java service from M1 PR #31. Keep main buildable until the service lands. */
@Component
final class M1ClassroomBridge {
    private static final String TYPE = "com.campus.m1.ClassroomOccupationService";
    private final ApplicationContext context;
    private final ClassroomDirectory rooms;

    M1ClassroomBridge(ApplicationContext context, ClassroomDirectory rooms) {
        this.context = context;
        this.rooms = rooms;
    }

    boolean installed() {
        return ClassUtils.isPresent(TYPE, context.getClassLoader());
    }

    private Object service() {
        if (!installed()) throw new IllegalStateException("M1 服务尚未安装");
        return context.getBean(ClassUtils.resolveClassName(TYPE, context.getClassLoader()));
    }

    private Object invoke(Object bean, String name, Object... args) {
        Method method = ClassUtils.getMethodIfAvailable(bean.getClass(), name, (Class<?>[]) null);
        if (method == null || method.getParameterCount() != args.length) {
            throw new IllegalStateException("M1 接口不匹配");
        }
        return ReflectionUtils.invokeMethod(method, bean, args);
    }

    void lock(long room) {
        service();
        rooms.lockForReservation(room);
    }

    void occupy(String id, long room, LocalDateTime start, LocalDateTime end, long operator) {
        Object result = invoke(service(), "occupyRoom", id, room, start, end, operator);
        verify(result, id, room, "ACTIVE");
        // A concurrent or inconsistent reservation must roll the entire M1 call back.
        if (!Integer.valueOf(0).equals(invoke(result, "cancelledPendingCount"))) {
            throw ApiException.conflict("M2_ROOM_UNAVAILABLE", "已有个人预约");
        }
    }

    private void verify(Object result, String id, long room, String status) {
        if (result == null || !id.equals(invoke(result, "applicationId"))
                || !Long.valueOf(room).equals(invoke(result, "roomId")) || !status.equals(invoke(result, "status"))) {
            throw new IllegalStateException("M1 未确认资源操作");
        }
    }

    void release(String id, long room, long operator, String reason) {
        verify(invoke(service(), "releaseRoom", id, room, operator, reason), id, room, "RELEASED");
    }
}
