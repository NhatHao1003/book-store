package com.bookstore.service;

import com.bookstore.dto.AdminDtos;
import com.bookstore.dto.AdminDtos.AccountRow;
import com.bookstore.dto.ApiDtos.PageResponse;
import com.bookstore.entity.Account;
import com.bookstore.exception.BusinessException;
import com.bookstore.repository.AccountRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class AdminAccountService {
    private final AccountRepository accounts;
    public AdminAccountService(AccountRepository accounts) { this.accounts=accounts; }

    @Transactional(readOnly=true)
    public PageResponse<AccountRow> list(String q,String status,Pageable page) {
        if(status!=null && !Set.of("ACTIVE","BLOCKED").contains(status)) throw new BusinessException(400,"INVALID_STATUS","Trạng thái không hợp lệ.");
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
        if(!status.equals(account.getStatus())) {
            if("BLOCKED".equals(status)) account.setTokenVersion(account.getTokenVersion() + 1);
            account.setStatus(status);
        }
        return row(account);
    }
    private AccountRow row(Account a) { return new AccountRow(a.getId(),a.getFullName(),a.getEmail(),a.getPhone(),a.getAddress(),a.getStatus()); }
}
