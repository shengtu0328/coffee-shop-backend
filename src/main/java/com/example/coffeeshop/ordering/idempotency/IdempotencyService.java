package com.example.coffeeshop.ordering.idempotency;

import com.example.coffeeshop.shared.error.ApiException;
import com.example.coffeeshop.shared.error.ErrorCodes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class IdempotencyService {

    public static final String SCOPE_CREATE_ORDER = "CREATE_ORDER";
    public static final String SCOPE_PAYMENT = "PAYMENT";

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRecordRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void validateKey(String key) {
        if (key == null || key.trim().isEmpty() || key.length() < 8 || key.length() > 128) {
            throw ApiException.badRequest(ErrorCodes.INVALID_IDEMPOTENCY_KEY,
                    "Idempotency-Key must be between 8 and 128 characters long.");
        }
    }

    public Optional<IdempotencyRecordEntity> find(String scope, String key) {
        return repository.findByScopeAndIdempotencyKey(scope, key);
    }

    public void assertSameRequest(IdempotencyRecordEntity record, String requestHash) {
        if (!record.getRequestHash().equals(requestHash)) {
            throw ApiException.conflict(ErrorCodes.IDEMPOTENCY_KEY_REUSED,
                    "Key has already been used with a different request body.", null);
        }
    }

    public <T> T readResponse(IdempotencyRecordEntity record, Class<T> responseType) {
        try {
            return objectMapper.readValue(record.getResponseBody(), responseType);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored idempotent response could not be read", exception);
        }
    }

    public void save(String scope, String key, String requestHash, int responseStatus,
                     Object response, String orderId, Instant createdAt) {
        String responseBody;
        try {
            responseBody = objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Response could not be serialized", exception);
        }
        repository.saveAndFlush(new IdempotencyRecordEntity(scope, key, requestHash, responseStatus,
                responseBody, orderId, createdAt));
    }
}
