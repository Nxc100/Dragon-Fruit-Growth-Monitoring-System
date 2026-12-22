package cn.dragonfruit.growth.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class ApiErrors {
    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(Problem.class)
    public ResponseEntity<Reply> business(Problem e) {
        return response(e.status, e.code, e.getMessage(), e.data);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Reply> fields(MethodArgumentNotValidException e) {
        var fields = new LinkedHashMap<String, String>();
        e.getBindingResult().getFieldErrors().forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return response(400, "INVALID_INPUT", "请核对标记的字段", Map.of("fieldErrors", fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingRequestValueException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Reply> input(Exception e) {
        return response(400, "INVALID_INPUT", "请求字段不完整或格式错误", null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Reply> tooLarge(MaxUploadSizeExceededException e) {
        return response(413, "FILE_TOO_LARGE", "头像大小不能超过 2 MiB", null);
    }

    @ExceptionHandler({DataIntegrityViolationException.class, TransientDataAccessException.class})
    public ResponseEntity<Reply> conflict(Exception e) {
        return response(409, "STATE_CONFLICT", "数据重复或状态已变化，请核对输入后重试", null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Reply> unexpected(Exception e) {
        var requestId = UUID.randomUUID().toString();
        LOG.error("Request {} failed ({})", requestId, e.getClass().getSimpleName());
        return response(500, "INTERNAL_ERROR", "操作失败，请重试", Map.of("requestId", requestId));
    }

    private ResponseEntity<Reply> response(int status, String code, String message, Object data) {
        return ResponseEntity.status(status).body(new Reply(code, message, data));
    }
}
