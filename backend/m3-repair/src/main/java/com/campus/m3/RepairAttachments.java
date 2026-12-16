package com.campus.m3;

import static com.campus.m3.RepairContracts.Stage;
import static com.campus.m3.RepairStore.now;

import com.campus.common.exception.ApiException;
import com.campus.d.rbac.security.CurrentUser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class RepairAttachments {
    record Download(Resource file, String mediaType) {}

    private final RepairStore store;
    private final Path root;

    RepairAttachments(RepairStore store, @Value("${app.repair.attachment-dir:./data/repair-attachments}") String path) {
        this.store = store;
        this.root = Path.of(path).toAbsolutePath().normalize();
    }

    long upload(CurrentUser actor, Stage stage, MultipartFile file) {
        if (stage == Stage.RESULT && !actor.hasRole("MAINTENANCE_WORKER")) {
            throw ApiException.forbidden();
        }
        if (file.isEmpty() || file.getSize() > 5_000_000) {
            throw ApiException.validation("file", "图片大小须为 1 字节至 5 MB");
        }
        String key = UUID.randomUUID().toString();
        Path target = root.resolve(key);
        try {
            byte[] bytes = file.getBytes();
            String mime = imageType(bytes);
            Files.createDirectories(root);
            Files.write(target, bytes, java.nio.file.StandardOpenOption.CREATE_NEW);
            var holder = new GeneratedKeyHolder();
            var time = now();
            try {
                store.db().update("""
                        INSERT INTO m3_repair_attachment(uploader_id,stage,storage_key,mime_type,file_size,sha256,
                            status,expires_at,created_at)
                        VALUES (:user,:stage,:key,:mime,:size,:hash,'TEMP',:expires,:now)
                        """, new MapSqlParameterSource(Map.of("user", actor.id(), "stage", stage.name(), "key", key,
                        "mime", mime, "size", bytes.length, "hash", sha256(bytes), "expires", time.plusHours(24),
                        "now", time)), holder, new String[]{"id"});
            } catch (RuntimeException failure) {
                Files.deleteIfExists(target);
                throw failure;
            }
            return holder.getKey().longValue();
        } catch (IOException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ATTACHMENT_STORAGE_ERROR", "图片存储暂不可用");
        }
    }

    void bind(long order, long uploader, Stage stage, List<Long> ids, LocalDateTime time) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        if (ids.stream().anyMatch(java.util.Objects::isNull) || ids.stream().distinct().count() != ids.size()) {
            throw ApiException.validation("attachmentIds", "附件 ID 必须有效且唯一");
        }
        int changed = store.db().update("""
                UPDATE m3_repair_attachment SET status='BOUND', order_id=:order, bound_at=:now
                WHERE id IN (:ids) AND uploader_id=:uploader AND stage=:stage AND status='TEMP' AND expires_at>:now
                """, Map.of("ids", ids, "order", order, "uploader", uploader, "stage", stage.name(), "now", time));
        if (changed != ids.size()) {
            throw ApiException.validation("attachmentIds", "附件已过期、已绑定或不属于当前用户和阶段");
        }
    }

    @Scheduled(fixedDelay = 3600000)
    void cleanup() {
        var expired = store.db().queryForList("""
                SELECT id,storage_key FROM m3_repair_attachment WHERE status='TEMP' AND expires_at<=:now LIMIT 100
                """, Map.of("now", now()));
        for (var item : expired) {
            if (store.db().update("""
                    UPDATE m3_repair_attachment SET status='REMOVED'
                    WHERE id=:id AND status='TEMP' AND expires_at<=:now
                    """, Map.of("id", item.get("id"), "now", now())) == 1) {
                try {
                    Files.deleteIfExists(root.resolve((String) item.get("storage_key")));
                } catch (IOException failure) {
                    org.slf4j.LoggerFactory.getLogger(RepairAttachments.class)
                            .warn("Could not remove expired repair attachment {}", item.get("id"));
                }
            }
        }
    }

    Download download(CurrentUser actor, long orderId, long id) {
        var order = store.order(orderId, false);
        store.requireRead(actor, order);
        var rows = store.db().queryForList("""
                SELECT storage_key,mime_type FROM m3_repair_attachment
                WHERE id=:id AND order_id=:order AND status='BOUND'
                """, Map.of("id", id, "order", orderId));
        if (rows.isEmpty()) {
            throw ApiException.notFound("ATTACHMENT_NOT_FOUND", "附件不存在");
        }
        var row = rows.get(0);
        Resource file = new FileSystemResource(root.resolve((String) row.get("storage_key")));
        if (!file.isReadable()) {
            throw ApiException.notFound("ATTACHMENT_NOT_FOUND", "附件不存在");
        }
        return new Download(file, (String) row.get("mime_type"));
    }

    static String imageType(byte[] contents) {
        var hex = HexFormat.of();
        if (contents.length >= 12) {
            String prefix = hex.formatHex(contents, 0, 12);
            if (prefix.startsWith("89504e470d0a1a0a0000000d")) {
                return "image/png";
            }
            if (prefix.startsWith("ffd8ff")) {
                return "image/jpeg";
            }
            if (prefix.startsWith("52494646") && prefix.endsWith("57454250")) {
                return "image/webp";
            }
        }
        throw ApiException.validation("file", "仅支持 PNG、JPEG 和 WebP 图片");
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
