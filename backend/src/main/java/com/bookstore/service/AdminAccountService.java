package com.bookstore.service;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.AccountRow;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.entity.Account;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.*;
import com.bookstore.tracking.ActivityEventRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class AdminAccountService {
    private final AccountRepository accounts;
    private final OrderRepository orders;
    private final BookReviewRepository bookReviews;
    private final CartRepository carts;
    private final CartMergeReceiptRepository receipts;
    private final OrderStatusHistoryRepository history;
    private final ActivityEventRepository events;

    public AdminAccountService(AccountRepository accounts, OrderRepository orders, BookReviewRepository bookReviews,
                               CartRepository carts, CartMergeReceiptRepository receipts,
                               OrderStatusHistoryRepository history, ActivityEventRepository events) {
        this.accounts = accounts;
        this.orders = orders;
        this.bookReviews = bookReviews;
        this.carts = carts;
        this.receipts = receipts;
        this.history = history;
        this.events = events;
    }

    @Transactional(readOnly=true)
    public PageResponse<AccountRow> list(String q,String status,Pageable page) {
        if(status!=null && !Set.of("PENDING_VERIFICATION","ACTIVE","BLOCKED").contains(status)) throw new BusinessException(400,"INVALID_STATUS","Trạng thái không hợp lệ.");
        return AdminDtos.page(accounts.findAll((root,query,cb)-> {
            var conditions=new ArrayList<jakarta.persistence.criteria.Predicate>();
            conditions.add(cb.equal(root.get("role"),"CUSTOMER"));
            if(status!=null) conditions.add(cb.equal(root.get("status"),status));
            if(q!=null && !q.isBlank()) {
                String term="%"+q.trim().toLowerCase(Locale.ROOT).replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";
                conditions.add(cb.or(cb.like(cb.lower(root.get("fullName")),term,'\\'),cb.like(cb.lower(root.get("email")),term,'\\'),cb.like(root.get("phone"),term,'\\')));
            }
            return cb.and(conditions.toArray(jakarta.persistence.criteria.Predicate[]::new));
        },page).map(this::row));
    }

    @Transactional
    public AccountRow setStatus(Long id,String status) {
        if(!Set.of("ACTIVE","BLOCKED").contains(status)) throw new BusinessException(400,"INVALID_STATUS","Trạng thái không hợp lệ.");
        var account=accounts.lockById(id).orElseThrow(()->new BusinessException(404,"ACCOUNT_NOT_FOUND","Không tìm thấy tài khoản."));
        if(!"CUSTOMER".equals(account.getRole())) throw new BusinessException(403,"FORBIDDEN","Chỉ quản lý tài khoản khách hàng.");
        if("PENDING_VERIFICATION".equals(account.getStatus()))
            throw new BusinessException(409,"EMAIL_NOT_VERIFIED","Không thể thay đổi trạng thái trước khi email được xác minh.");
        if(!status.equals(account.getStatus())) {
            if("BLOCKED".equals(status)) account.setTokenVersion(account.getTokenVersion() + 1);
            account.setStatus(status);
        }
        return row(account);
    }

    @Transactional
    public void delete(Long id, Long actorId) {
        var account = accounts.lockById(id)
                .orElseThrow(() -> new BusinessException(404, "ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản."));
        if (!"CUSTOMER".equals(account.getRole())) {
            throw new BusinessException(403, "FORBIDDEN", "Chỉ quản lý tài khoản khách hàng.");
        }
        if (actorId != null && actorId.equals(id)) {
            throw new BusinessException(403, "FORBIDDEN", "Không thể xóa chính tài khoản đang thao tác.");
        }
        var reasons = new ArrayList<String>();
        if (orders.existsByAccountId(id)) reasons.add("đơn hàng");
        if (bookReviews.existsByAccountId(id)) reasons.add("đánh giá");
        if (carts.existsByAccountId(id)) reasons.add("giỏ hàng");
        if (receipts.existsByAccountId(id)) reasons.add("lịch sử gộp giỏ");
        if (history.existsByChangedBy(id)) reasons.add("lịch sử đơn hàng");
        boolean hasTracking = events.existsByAccountId(id);
        if (hasTracking) reasons.add("lịch sử tương tác");
        if (!reasons.isEmpty()) {
            String detail = reasons.size() == 1 && hasTracking
                    ? "Không thể xóa tài khoản vì còn lịch sử tương tác."
                    : "Không thể xóa tài khoản vì còn dữ liệu liên quan: " + String.join(", ", reasons) + ".";
            throw new BusinessException(409, "ACCOUNT_IN_USE", detail);
        }
        accounts.delete(account);
        accounts.flush();
    }

    private AccountRow row(Account a) { return new AccountRow(a.getId(),a.getFullName(),a.getEmail(),a.getPhone(),a.getAddress(),a.getStatus()); }
}
