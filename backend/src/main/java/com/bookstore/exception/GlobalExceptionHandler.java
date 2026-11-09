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
    public ProblemDetail conflict(Exception e) {
        return problem(409, "DATA_CONFLICT", "Dữ liệu đã tồn tại hoặc đang được sử dụng.");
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
