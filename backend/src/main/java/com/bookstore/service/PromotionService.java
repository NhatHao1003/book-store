package com.bookstore.service;

import com.bookstore.entity.Promotion;
import com.bookstore.repository.CartRepository;
import com.bookstore.repository.OrderRepository;
import com.bookstore.repository.PromotionRepository;
import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.math.*;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.List;
import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.*;
import com.bookstore.dto.ApiDtos.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PromotionService {
    private final PromotionRepository repository;
    private final OrderRepository orders;
    private final CartRepository carts;

    public PromotionService(PromotionRepository r, OrderRepository orders, CartRepository carts) {
        repository = r;
        this.orders = orders;
        this.carts = carts;
    }

    public String normalize(String code) {
        return code == null || code.isBlank() ? null : code.trim().toUpperCase(Locale.ROOT);
    }

    public Promotion find(String code, boolean lock) {
        return (lock ? repository.lockByCode(normalize(code)) : repository.findByCode(normalize(code))).orElseThrow(
                () -> new BusinessException(400, "INVALID_PROMOTION", "Mã giảm giá không tồn tại."));
    }

    public BigDecimal discount(Promotion p, BigDecimal subtotal) {
        var result=evaluate(p,subtotal,true,LocalDateTime.now());
        if ("MIN_ORDER_NOT_MET".equals(result.reasonCode()))
            throw new BusinessException(400, "PROMOTION_MINIMUM", "Đơn hàng chưa đạt giá trị tối thiểu để áp dụng mã.");
        if (!result.eligible())
            throw new BusinessException(400,"INVALID_PROMOTION","Mã giảm giá đã hết hạn hoặc hết lượt dùng.");
        return result.discountAmount();
    }

    public record Eligibility(boolean eligible,String reasonCode,BigDecimal missingAmount,BigDecimal discountAmount) {}

    public String status(Promotion p,LocalDateTime now) {
        if (!p.isActive()) return "DISABLED";
        if (now.isBefore(p.getStartAt())) return "UPCOMING";
        if (!now.isBefore(p.getEndAt())) return "EXPIRED";
        if (p.getUsedCount()>=p.getUsageLimit()) return "EXHAUSTED";
        return "ACTIVE";
    }

    public Eligibility evaluate(Promotion p,BigDecimal subtotal,boolean hasItems,LocalDateTime now) {
        String reason=!hasItems?"EMPTY_CART":switch(status(p,now)) {
            case "DISABLED" -> "DISABLED"; case "UPCOMING" -> "NOT_STARTED";
            case "EXPIRED" -> "EXPIRED"; case "EXHAUSTED" -> "USAGE_LIMIT_REACHED";
            default -> subtotal.compareTo(p.getMinOrderValue())<0?"MIN_ORDER_NOT_MET":null;
        };
        if (reason!=null) return new Eligibility(false,reason,
                "MIN_ORDER_NOT_MET".equals(reason)?p.getMinOrderValue().subtract(subtotal):BigDecimal.ZERO,BigDecimal.ZERO);
        BigDecimal amount = "PERCENT".equals(p.getDiscountType()) ? subtotal.multiply(p.getDiscountValue())
                .divide(new BigDecimal("100"), 0, RoundingMode.DOWN) : p.getDiscountValue();
        if (p.getMaxDiscountAmount() != null)
            amount = amount.min(p.getMaxDiscountAmount());
        return new Eligibility(true,null,BigDecimal.ZERO,amount.min(subtotal).max(BigDecimal.ZERO));
    }

    @Transactional(readOnly=true)
    public List<AvailableVoucher> available(BigDecimal subtotal,boolean hasItems) {
        var now=LocalDateTime.now();
        return repository.findAvailable(now).stream().map(p -> {
            var e=evaluate(p,subtotal,hasItems,now);
            return new AvailableVoucher(p.getId(),p.getCode(),p.getName(),p.getDiscountType(),p.getDiscountValue(),p.getMinOrderValue(),
                    p.getMaxDiscountAmount(),p.getEndAt(),e.eligible(),e.reasonCode(),e.missingAmount(),e.discountAmount());
        }).sorted(java.util.Comparator.comparing(AvailableVoucher::eligible).reversed()
                .thenComparing(AvailableVoucher::endAt).thenComparing(AvailableVoucher::id)).toList();
    }

    @Transactional(readOnly=true)
    public PageResponse<PromotionRow> adminList(String q,String filter,Pageable page) {
        var now=LocalDateTime.now();
        if(filter!=null && !filter.isBlank() && !List.of("DISABLED","UPCOMING","EXPIRED","EXHAUSTED","ACTIVE").contains(filter))
            throw new BusinessException(400,"INVALID_STATUS","Trạng thái không hợp lệ.");
        Specification<Promotion> spec=(root,query,cb)-> {
            var conditions=new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if(q!=null && !q.isBlank()) {
                String pattern="%"+q.trim().toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
                conditions.add(cb.or(cb.like(cb.lower(root.get("code")),pattern,'!'),cb.like(cb.lower(root.get("name")),pattern,'!')));
            }
            if(filter!=null && !filter.isBlank()) conditions.add(switch(filter) {
                case "DISABLED" -> cb.isFalse(root.get("active"));
                case "UPCOMING" -> cb.and(cb.isTrue(root.get("active")),cb.greaterThan(root.get("startAt"),now));
                case "EXPIRED" -> cb.and(cb.isTrue(root.get("active")),cb.lessThanOrEqualTo(root.get("startAt"),now),cb.lessThanOrEqualTo(root.get("endAt"),now));
                case "EXHAUSTED" -> cb.and(cb.isTrue(root.get("active")),cb.lessThanOrEqualTo(root.get("startAt"),now),cb.greaterThan(root.get("endAt"),now),cb.ge(root.get("usedCount"),root.get("usageLimit")));
                default -> cb.and(cb.isTrue(root.get("active")),cb.lessThanOrEqualTo(root.get("startAt"),now),cb.greaterThan(root.get("endAt"),now),cb.lt(root.get("usedCount"),root.get("usageLimit")));
            });
            return cb.and(conditions.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return AdminDtos.page(repository.findAll(spec,page).map(p->row(p,now)));
    }

    @Transactional(readOnly=true)
    public PromotionRow adminDetail(Long id) { return row(repository.findById(id).orElseThrow(this::missing),LocalDateTime.now()); }

    private BusinessException missing() { return new BusinessException(404,"PROMOTION_NOT_FOUND","Không tìm thấy voucher."); }
    private PromotionRow row(Promotion p,LocalDateTime now) { return new PromotionRow(p.getId(),p.getCode(),p.getName(),p.getDiscountType(),p.getDiscountValue(),p.getMinOrderValue(),p.getMaxDiscountAmount(),p.getUsageLimit(),p.getUsedCount(),p.getStartAt(),p.getEndAt(),p.isActive(),status(p,now)); }
    private void validate(LocalDateTime start,LocalDateTime end,int limit,int used) {
        if(!start.isBefore(end)) throw new BusinessException(400,"INVALID_PROMOTION_TIME","Thời gian bắt đầu phải trước thời gian kết thúc.");
        if(limit<used) throw new BusinessException(409,"PROMOTION_USAGE_LIMIT","Giới hạn không được nhỏ hơn số lượt đã dùng.");
    }

    @Transactional
    public PromotionRow create(PromotionCreateRequest r) {
        validate(r.startAt(),r.endAt(),r.usageLimit(),0);
        if(repository.findByCode(r.code()).isPresent()) throw new BusinessException(409,"PROMOTION_CODE_EXISTS","Mã voucher đã tồn tại.");
        var p=new Promotion(); p.setCode(r.code()); p.setDiscountType("PERCENT");
        assign(p,r.name(),r.discountValue(),r.minOrderValue(),r.maxDiscountAmount(),r.usageLimit(),r.startAt(),r.endAt(),r.active());
        return row(repository.saveAndFlush(p),LocalDateTime.now());
    }

    @Transactional
    public PromotionRow update(Long id,PromotionUpdateRequest r) {
        var p=repository.lockById(id).orElseThrow(this::missing);
        if(!"PERCENT".equals(p.getDiscountType())) throw new BusinessException(409,"LEGACY_PROMOTION","Voucher cố định chỉ được bật hoặc tắt.");
        validate(r.startAt(),r.endAt(),r.usageLimit(),p.getUsedCount());
        assign(p,r.name(),r.discountValue(),r.minOrderValue(),r.maxDiscountAmount(),r.usageLimit(),r.startAt(),r.endAt(),r.active());
        return row(p,LocalDateTime.now());
    }

    private void assign(Promotion p,String name,BigDecimal value,BigDecimal min,BigDecimal cap,int limit,LocalDateTime start,LocalDateTime end,boolean active) {
        p.setName(name); p.setDiscountValue(value); p.setMinOrderValue(min); p.setMaxDiscountAmount(cap);
        p.setUsageLimit(limit); p.setStartAt(start); p.setEndAt(end); p.setActive(active);
    }

    @Transactional
    public PromotionRow setActive(Long id,boolean active) {
        var p=repository.lockById(id).orElseThrow(this::missing); p.setActive(active); return row(p,LocalDateTime.now());
    }

    @Transactional
    public void delete(Long id) {
        var p = repository.lockById(id).orElseThrow(this::missing);
        var reasons = new java.util.ArrayList<String>();
        if (orders.existsByPromotionCode(p.getCode())) reasons.add("đơn hàng");
        if (carts.existsByPromotionCode(p.getCode())) reasons.add("giỏ hàng");
        if (p.getUsedCount() > 0) reasons.add("đã ghi nhận lượt sử dụng");
        if (!reasons.isEmpty()) {
            throw new BusinessException(409, "PROMOTION_IN_USE",
                    "Không thể xóa khuyến mãi vì còn dữ liệu liên quan: " + String.join(", ", reasons) + ".");
        }
        repository.delete(p);
        repository.flush();
    }
}
