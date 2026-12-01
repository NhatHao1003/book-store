package com.bookstore.exception;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.ConcurrencyFailureException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ProblemDetail business(BusinessException e) {
        return problem(e.status, e.code, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validation(MethodArgumentNotValidException e) {
        var p = problem(400, "VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.");
        Map<String, String> errors = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors()
                .forEach(f -> errors.putIfAbsent(f.getField(), "Thông tin không hợp lệ hoặc còn thiếu."));
        p.setProperty("errors", errors);
        return p;
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ProblemDetail malformed(Exception e) {
        return problem(400, "INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail conflict(DataIntegrityViolationException e) {
        var mapped = mapDeleteForeignKey(e);
        return mapped != null ? mapped : problem(409, "DATA_CONFLICT", "Dữ liệu đã tồn tại hoặc đang được sử dụng.");
    }

    private ProblemDetail mapDeleteForeignKey(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (!(cause instanceof java.sql.SQLException sql)) continue;
            String message = sql.getMessage() == null ? "" : sql.getMessage().toLowerCase(java.util.Locale.ROOT);
            boolean deleteFk = sql.getErrorCode() == 1451
                    || message.contains("cannot delete or update a parent row")
                    || ("23503".equals(sql.getSQLState()) && message.contains("fk_"));
            if (!deleteFk) continue;
            if (message.contains("fk_books_categories")) {
                return problem(409, "CATEGORY_IN_USE", "Không thể xóa thể loại vì còn sách liên kết, bao gồm sách ngừng bán.");
            }
            if (message.contains("fk_orders_promo")) {
                return problem(409, "PROMOTION_IN_USE", "Không thể xóa khuyến mãi vì còn dữ liệu liên quan: đơn hàng.");
            }
            if (message.contains("fk_orders_account")) {
                return problem(409, "ACCOUNT_IN_USE", "Không thể xóa tài khoản vì còn dữ liệu liên quan: đơn hàng.");
            }
            if (message.contains("fk_book_reviews_account") || message.contains("fk_review_account")) {
                return problem(409, "ACCOUNT_IN_USE", "Không thể xóa tài khoản vì còn dữ liệu liên quan: đánh giá.");
            }
            if (message.contains("fk_carts_account")) {
                return problem(409, "ACCOUNT_IN_USE", "Không thể xóa tài khoản vì còn dữ liệu liên quan: giỏ hàng.");
            }
            if (message.contains("fk_cart_merge_account")) {
                return problem(409, "ACCOUNT_IN_USE", "Không thể xóa tài khoản vì còn dữ liệu liên quan: lịch sử gộp giỏ.");
            }
            if (message.contains("fk_history_actor")) {
                return problem(409, "ACCOUNT_IN_USE", "Không thể xóa tài khoản vì còn dữ liệu liên quan: lịch sử đơn hàng.");
            }
        }
        return null;
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ProblemDetail concurrency(Exception e) {
        return problem(409, "CONCURRENT_CHANGE", "Dữ liệu vừa thay đổi. Vui lòng thử lại.");
    }

    public static ProblemDetail problem(int status, String code, String detail) {
        var p = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        p.setProperty("code", code);
        return p;
    }
}
