package com.healingmap.admin;

import com.healingmap.photo.ImageInspector;
import com.healingmap.photo.PhotoStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminShopController {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(AdminShopController.class);
    private static final int MAX_PHOTOS = 10;
    private static final long MAX_BYTES = 10 * 1024 * 1024;
    private static final java.util.regex.Pattern TIME_RE =
            java.util.regex.Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Set<String> SHOP_STATUSES =
            Set.of("DRAFT","PENDING","APPROVED","PUBLISHED","SUSPENDED","ARCHIVED");

    private final JdbcTemplate jdbc;
    private final PhotoStorage storage;
    private final AuditLogger audit;

    public AdminShopController(JdbcTemplate jdbc, PhotoStorage storage, AuditLogger audit) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.audit = audit;
    }

    // ---------- regions ----------

    @GetMapping("/regions")
    public List<Map<String, Object>> regions() {
        return jdbc.queryForList(
                "SELECT id, code, name, level, dong_type, is_visible, sort_order FROM regions " +
                "WHERE level='dong' ORDER BY sort_order, name");
    }

    public record RegionUpdateRequest(@NotNull Long id, boolean isVisible, int sortOrder) {}

    @PutMapping("/regions")
    @Transactional
    public ResponseEntity<?> updateRegions(@Valid @RequestBody List<RegionUpdateRequest> updates,
                                           Authentication auth) {
        for (RegionUpdateRequest r : updates) {
            int n = jdbc.update(
                    "UPDATE regions SET is_visible=?, sort_order=? WHERE id=? AND level='dong'",
                    r.isVisible(), r.sortOrder(), r.id());
            if (n == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid region " + r.id());
        }
        audit.log(auth.getName(), "region", 0L, "REGION_UPDATE", Map.of("count", updates.size()));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ---------- shops ----------

    @GetMapping("/shops")
    public List<Map<String, Object>> listShops(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) String q) {
        StringBuilder sql = new StringBuilder(
                "SELECT s.id, s.name, s.status, s.phone, s.address, s.updated_at, r.name AS dong " +
                "FROM shops s JOIN regions r ON s.region_id=r.id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND s.status=?");
            args.add(status);
        }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (s.name ILIKE ? OR s.address ILIKE ?)");
            args.add("%" + q + "%");
            args.add("%" + q + "%");
        }
        sql.append(" ORDER BY s.updated_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    @GetMapping("/shops/{id}")
    public Map<String, Object> shopDetail(@PathVariable long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT s.*, r.name AS dong, r.code AS dong_code FROM shops s JOIN regions r ON s.region_id=r.id WHERE s.id=?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Map<String, Object> shop = new HashMap<>(rows.get(0));
        shop.put("photos", jdbc.queryForList(
                "SELECT id, storage_key, alt_text, mime_type, size_bytes, is_primary, sort_order " +
                "FROM shop_photos WHERE shop_id=? ORDER BY sort_order", id));
        shop.put("hours", jdbc.queryForList(
                "SELECT day_of_week AS \"dayOfWeek\", open_time AS \"openTime\", close_time AS \"closeTime\", is_closed AS \"isClosed\", note " +
                "FROM business_hours WHERE shop_id=? ORDER BY day_of_week", id));
        shop.put("audit", jdbc.queryForList(
                "SELECT a.action, a.summary, a.created_at, u.display_name AS admin " +
                "FROM audit_logs a LEFT JOIN admin_users u ON a.admin_user_id=u.id " +
                "WHERE a.target_type='shop' AND a.target_id=? ORDER BY a.id DESC LIMIT 20", id));
        return shop;
    }

    public record ShopCreateRequest(
            @NotNull Long regionId,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 4000) String intro,
            @NotBlank @Size(max = 200) String address,
            @Size(max = 200) String roadAddress,
            Double lat, Double lng,
            @NotBlank @Pattern(regexp = "^[0-9-]{9,20}$") String phone) {}

    public record ShopUpdateRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 4000) String intro,
            @NotBlank @Size(max = 200) String address,
            @Size(max = 200) String roadAddress,
            Double lat, Double lng,
            @NotBlank @Pattern(regexp = "^[0-9-]{9,20}$") String phone,
            Long version) {}

    @PostMapping("/shops")
    @Transactional
    public Map<String, Object> createShop(@Valid @RequestBody ShopCreateRequest req, Authentication auth) {
        requireDong(req.regionId());
        try {
            Long id = jdbc.queryForObject(
                    "INSERT INTO shops (region_id,name,intro,address,road_address,lat,lng,phone,created_by) " +
                    "VALUES (?,?,?,?,?,?,?,?,(SELECT id FROM admin_users WHERE username=?)) RETURNING id",
                    Long.class, req.regionId(), req.name(), req.intro(), req.address(),
                    req.roadAddress(), req.lat(), req.lng(), req.phone(), auth.getName());
            audit.log(auth.getName(), "shop", id, "CREATE", Map.of(
                    "name", req.name(), "regionId", req.regionId(), "address", req.address(),
                    "phone", req.phone()));
            return Map.of("id", id, "status", "DRAFT");
        } catch (DataAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "shop create rejected: region/constraint");
        }
    }

    @PutMapping("/shops/{id}")
    @Transactional
    public Map<String, Object> updateShop(@PathVariable long id,
                                          @Valid @RequestBody ShopUpdateRequest req,
                                          Authentication auth) {
        String status = shopStatus(id);
        Map<String, Object> before = jdbc.queryForMap(
                "SELECT name, intro, address, road_address, lat, lng, phone FROM shops WHERE id=?", id);
        int n;
        try {
            n = jdbc.update(
                    "UPDATE shops SET name=?, intro=?, address=?, road_address=?, lat=?, lng=?, phone=?, " +
                    "version=version+1, updated_by=(SELECT id FROM admin_users WHERE username=?) " +
                    "WHERE id=? AND (?::bigint IS NULL OR version=?)",
                    req.name(), req.intro(), req.address(), req.roadAddress(),
                    req.lat(), req.lng(), req.phone(), auth.getName(), id, req.version(), req.version());
        } catch (DataAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "update rejected");
        }
        if (n == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "version conflict");
        }
        // 공개 상태 샵 수정 → 자동 재심사 전환 (문서03 §4)
        if ("PUBLISHED".equals(status)) {
            jdbc.update("UPDATE shops SET status='PENDING' WHERE id=?", id);
        }
        Map<String, Object> changed = new LinkedHashMap<>();
        changed.put("name", req.name());
        changed.put("intro", req.intro());
        changed.put("address", req.address());
        changed.put("roadAddress", req.roadAddress());
        changed.put("lat", req.lat());
        changed.put("lng", req.lng());
        changed.put("phone", req.phone());
        Map<String, Object> diff = new LinkedHashMap<>();
        Map<String, String> keys = Map.of("name","name","intro","intro","address","address",
                "roadAddress","road_address","lat","lat","lng","lng","phone","phone");
        keys.forEach((k, col) -> {
            Object nv = changed.get(k);
            if (!Objects.equals(before.get(col), nv)) {
                diff.put(k, Map.of("from", String.valueOf(before.get(col)), "to", String.valueOf(nv)));
            }
        });
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("changed", diff);
        summary.put("repending", "PUBLISHED".equals(status));
        audit.log(auth.getName(), "shop", id, "UPDATE", summary);
        return Map.of("id", id, "name", req.name());
    }

    public record StatusRequest(@NotBlank String status) {}

    // 승인·공개·정지는 ADMIN만 (문서03 §4)
    @PostMapping("/shops/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> changeStatus(@PathVariable long id,
                                            @Valid @RequestBody StatusRequest req,
                                            Authentication auth) {
        String target = req.status();
        if (!SHOP_STATUSES.contains(target)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown status");
        }
        String current = shopStatus(id);
        int n;
        try {
            if ("APPROVED".equals(target) || "PUBLISHED".equals(target)) {
                n = jdbc.update(
                        "UPDATE shops SET status=?, approved_by=(SELECT id FROM admin_users WHERE username=?), approved_at=now(), " +
                        "updated_by=(SELECT id FROM admin_users WHERE username=?) WHERE id=?",
                        target, auth.getName(), auth.getName(), id);
            } else {
                n = jdbc.update(
                        "UPDATE shops SET status=?, updated_by=(SELECT id FROM admin_users WHERE username=?) WHERE id=?",
                        target, auth.getName(), id);
            }
        } catch (DataAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "invalid transition " + current + " -> " + target);
        }
        if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        audit.log(auth.getName(), "shop", id, "STATUS", Map.of("from", current, "to", target));
        return Map.of("id", id, "status", target);
    }

    public record HourRequest(
            @Min(0) @Max(6) int dayOfWeek,
            @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$") String openTime,
            @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$") String closeTime,
            boolean isClosed,
            @Size(max = 200) String note) {}

    @PutMapping("/shops/{id}/hours")
    @Transactional
    public ResponseEntity<?> putHours(@PathVariable long id,
                                      @Valid @RequestBody List<HourRequest> hours,
                                      Authentication auth) {
        requireShop(id);
        Set<Integer> days = new HashSet<>();
        for (HourRequest h : hours) {
            if (!days.add(h.dayOfWeek())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "duplicate dayOfWeek");
            }
            if (!h.isClosed() && (h.openTime() == null || h.closeTime() == null)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "open/close required");
            }
            if (!h.isClosed() && !(TIME_RE.matcher(h.openTime()).matches() && TIME_RE.matcher(h.closeTime()).matches())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid time format");
            }
        }
        jdbc.update("DELETE FROM business_hours WHERE shop_id=?", id);
        for (HourRequest h : hours) {
            jdbc.update(
                    "INSERT INTO business_hours (shop_id, day_of_week, open_time, close_time, is_closed, note) " +
                    "VALUES (?,?,?::time,?::time,?,?)",
                    id, h.dayOfWeek(), h.openTime(), h.closeTime(), h.isClosed(), h.note());
        }
        rependIfPublished(id);
        audit.log(auth.getName(), "shop", id, "HOURS", Map.of("count", hours.size()));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ---------- photos ----------

    @PostMapping("/shops/{id}/photos")
    @Transactional
    public Map<String, Object> uploadPhoto(@PathVariable long id,
                                           @RequestParam("file") MultipartFile file,
                                           Authentication auth) throws Exception {
        requireShop(id);
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shop_photos WHERE shop_id=?", Integer.class, id);
        if (count != null && count >= MAX_PHOTOS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "max photos reached");
        }
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "size limit");
        }
        byte[] data = file.getBytes();
        ImageInspector.ImageInfo info = ImageInspector.inspect(data);
        if (info == null) {
            log.warn("rejected upload shop={} bytes={} — undecodable or out-of-bounds image", id, data.length);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not an allowed image");
        }
        String declared = file.getContentType();
        String declaredBase = declared == null ? null
                : declared.split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
        if (declaredBase != null && declaredBase.startsWith("image/") && !declaredBase.equals(info.mime())) {
            log.warn("rejected upload shop={} declared={} detected={}",
                    id, com.healingmap.security.LogSafe.of(declaredBase), info.mime());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "content-type mismatch");
        }
        String mime = info.mime();

        String ext = switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String key = storage.save(id, data, ext);
        Long photoId;
        try {
            photoId = jdbc.queryForObject(
                    "INSERT INTO shop_photos (shop_id, storage_key, mime_type, size_bytes, is_primary, sort_order) " +
                    "VALUES (?,?,?,?, (SELECT COUNT(*)=0 FROM shop_photos WHERE shop_id=?), " +
                    "COALESCE((SELECT MAX(sort_order)+1 FROM shop_photos WHERE shop_id=?), 0)) RETURNING id",
                    Long.class, id, key, mime, data.length, id, id);
        } catch (DataAccessException e) {
            storage.delete(key); // DB 실패 시 파일 고아 방지
            throw e;
        }
        rependIfPublished(id);
        audit.log(auth.getName(), "shop", id, "PHOTO_ADD", Map.of("photo", photoId));
        return Map.of("id", photoId, "storageKey", key, "mimeType", mime);
    }

    public record PhotoOrderRequest(@NotNull List<Long> order, Long primaryId) {}

    @PutMapping("/shops/{id}/photos/order")
    @Transactional
    public ResponseEntity<?> reorderPhotos(@PathVariable long id,
                                           @Valid @RequestBody PhotoOrderRequest req,
                                           Authentication auth) {
        requireShop(id);
        List<Long> existing = jdbc.queryForList(
                "SELECT id FROM shop_photos WHERE shop_id=?", Long.class, id);
        if (req.order() == null || req.order().isEmpty()
                || !new HashSet<>(req.order()).containsAll(existing)
                || new HashSet<>(req.order()).size() != req.order().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "order must contain each shop photo id exactly once");
        }
        for (int i = 0; i < req.order().size(); i++) {
            jdbc.update("UPDATE shop_photos SET sort_order=? WHERE id=? AND shop_id=?",
                    i, req.order().get(i), id);
        }
        Long primary = req.primaryId() != null ? req.primaryId() : req.order().get(0);
        if (!existing.contains(primary)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "primaryId not a shop photo");
        }
        jdbc.update("UPDATE shop_photos SET is_primary=(id=?) WHERE shop_id=?", primary, id);
        rependIfPublished(id);
        audit.log(auth.getName(), "shop", id, "PHOTO_ORDER", Map.of("primary", primary));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @DeleteMapping("/photos/{photoId}")
    @Transactional
    public ResponseEntity<?> deletePhoto(@PathVariable long photoId, Authentication auth) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, shop_id, storage_key FROM shop_photos WHERE id=?", photoId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        long shopId = ((Number) rows.get(0).get("shop_id")).longValue();
        jdbc.update("DELETE FROM shop_photos WHERE id=?", photoId);
        storage.delete((String) rows.get(0).get("storage_key"));
        rependIfPublished(shopId);
        audit.log(auth.getName(), "shop", shopId, "PHOTO_DELETE", Map.of("photo", photoId));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    // ---------- audit logs ----------

    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public List<Map<String, Object>> auditLogs(@RequestParam(required = false) String targetType,
                                               @RequestParam(required = false) Long targetId,
                                               @RequestParam(defaultValue = "100") int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT a.id, a.action, a.summary, a.created_at, a.target_type, a.target_id, " +
                "u.display_name AS admin, u.username FROM audit_logs a " +
                "LEFT JOIN admin_users u ON a.admin_user_id=u.id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (targetType != null && !targetType.isBlank()) {
            sql.append(" AND a.target_type=?");
            args.add(targetType);
        }
        if (targetId != null) {
            sql.append(" AND a.target_id=?");
            args.add(targetId);
        }
        sql.append(" ORDER BY a.id DESC LIMIT ?");
        args.add(Math.min(limit, 500));
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    // ---------- helpers ----------

    private void requireShop(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM shops WHERE id=?", Integer.class, id);
        if (n == null || n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private void requireDong(long regionId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM regions WHERE id=? AND level='dong'", Integer.class, regionId);
        if (n == null || n == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid region");
    }

    private String shopStatus(long id) {
        List<String> s = jdbc.queryForList("SELECT status FROM shops WHERE id=?", String.class, id);
        if (s.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return s.get(0);
    }

    private void rependIfPublished(long shopId) {
        jdbc.update("UPDATE shops SET status='PENDING' WHERE id=? AND status='PUBLISHED'", shopId);
    }
}
