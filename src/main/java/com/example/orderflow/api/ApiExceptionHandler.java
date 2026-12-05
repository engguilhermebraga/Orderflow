package com.example.orderflow.api;

import com.example.orderflow.domain.availability.AvailabilityConfigurationIncompleteException;
import com.example.orderflow.domain.availability.OperatingConfigurationNotFoundException;
import com.example.orderflow.domain.availability.OperatingConfigurationVersionConflictException;
import com.example.orderflow.domain.order.CancellationWindowClosedException;
import com.example.orderflow.domain.order.CancellationPolicyUnavailableException;
import com.example.orderflow.domain.order.CatalogItemUnavailableException;
import com.example.orderflow.domain.order.InvalidOrderCurrencyException;
import com.example.orderflow.domain.order.InvalidOrderItemsException;
import com.example.orderflow.domain.order.InvalidScheduledTimeException;
import com.example.orderflow.domain.order.InvalidOrderTransitionException;
import com.example.orderflow.domain.order.MissingCancellationReasonException;
import com.example.orderflow.domain.order.OrderForbiddenException;
import com.example.orderflow.domain.order.OrderNotFoundException;
import com.example.orderflow.domain.order.OrderVersionConflictException;
import com.example.orderflow.domain.order.SlotUnavailableException;
import com.example.orderflow.infrastructure.order.OrderPersistenceInvariantException;
import com.example.orderflow.security.UnauthenticatedOrderRequestException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(OrderNotFoundException.class)
    ResponseEntity<ApiErrorResponse> notFound(
            OrderNotFoundException exception, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
                "O recurso solicitado não foi encontrado.", request);
    }

    @ExceptionHandler(OperatingConfigurationNotFoundException.class)
    ResponseEntity<ApiErrorResponse> operatingConfigurationNotFound(
            OperatingConfigurationNotFoundException exception, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "OPERATING_CONFIGURATION_NOT_FOUND",
                "A configuração de funcionamento não foi encontrada.", request);
    }

    @ExceptionHandler(OrderForbiddenException.class)
    ResponseEntity<ApiErrorResponse> forbidden(
            OrderForbiddenException exception, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN",
                "Você não tem permissão para executar esta ação.", request);
    }

    @ExceptionHandler({
            InvalidOrderTransitionException.class,
            CancellationWindowClosedException.class,
            CancellationPolicyUnavailableException.class,
            OrderVersionConflictException.class,
            SlotUnavailableException.class,
            OperatingConfigurationVersionConflictException.class,
            AvailabilityConfigurationIncompleteException.class,
            OrderPersistenceInvariantException.class
    })
    ResponseEntity<ApiErrorResponse> conflict(RuntimeException exception, HttpServletRequest request) {
        if (exception instanceof CancellationWindowClosedException) {
            return error(HttpStatus.CONFLICT, "ORDER_CANCELLATION_WINDOW_CLOSED",
                    "O prazo para cancelamento pelo cliente foi encerrado.", request);
        }
        if (exception instanceof OrderVersionConflictException) {
            return error(HttpStatus.CONFLICT, "ORDER_VERSION_CONFLICT",
                    "O pedido foi alterado por outra operação.", request);
        }
        if (exception instanceof SlotUnavailableException) {
            return error(HttpStatus.CONFLICT, "SLOT_UNAVAILABLE",
                    "A faixa de horário não está mais disponível.", request);
        }
        if (exception instanceof OperatingConfigurationVersionConflictException) {
            return error(HttpStatus.CONFLICT, "OPERATING_CONFIGURATION_VERSION_CONFLICT",
                    "A configuração foi alterada por outra operação.", request);
        }
        if (exception instanceof AvailabilityConfigurationIncompleteException) {
            return error(HttpStatus.CONFLICT, "AVAILABILITY_CONFIGURATION_INCOMPLETE",
                    "A política de disponibilidade ainda não foi configurada.", request);
        }
        if (exception instanceof CancellationPolicyUnavailableException) {
            return error(HttpStatus.CONFLICT, "CANCELLATION_POLICY_UNAVAILABLE",
                    "A política de cancelamento do tenant não está configurada.", request);
        }
        if (exception instanceof OrderPersistenceInvariantException) {
            return error(HttpStatus.CONFLICT, "ORDER_RESOURCE_CONFLICT",
                    "Não foi possível aplicar a alteração ao pedido.", request);
        }
        return error(HttpStatus.CONFLICT, "ORDER_INVALID_TRANSITION",
                "A transição solicitada não é permitida.", request);
    }

    @ExceptionHandler(MissingCancellationReasonException.class)
    ResponseEntity<ApiErrorResponse> missingReason(
            MissingCancellationReasonException exception, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Informe o motivo do cancelamento.", request);
    }

    @ExceptionHandler(UnauthenticatedOrderRequestException.class)
    ResponseEntity<ApiErrorResponse> unauthenticated(
            UnauthenticatedOrderRequestException exception, HttpServletRequest request) {
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Autenticação necessária.", request);
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            InvalidOrderItemsException.class,
            CatalogItemUnavailableException.class,
            InvalidOrderCurrencyException.class,
            InvalidScheduledTimeException.class,
            MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<ApiErrorResponse> invalidRequest(Exception exception, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "A requisição contém campos inválidos.", request);
    }

    private ResponseEntity<ApiErrorResponse> error(
            HttpStatus status, String code, String message, HttpServletRequest request) {
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                code,
                message,
                request.getRequestURI(),
                List.of(),
                UUID.randomUUID().toString());
        return ResponseEntity.status(status).body(body);
    }
}
