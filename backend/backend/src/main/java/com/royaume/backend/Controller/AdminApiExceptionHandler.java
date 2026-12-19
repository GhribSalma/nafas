package com.royaume.backend.Controller;

import com.royaume.backend.Service.AdminApiException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(assignableTypes = {
        AdminScheduleController.class, PlanningController.class, ClientBookingController.class, WaitlistController.class, ReformerAssessmentController.class
})
public class AdminApiExceptionHandler {
    @ExceptionHandler(AdminApiException.class)
    public ResponseEntity<Map<String, String>> handleAdminApiException(AdminApiException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleInvalidRequest(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage() == null
                        ? "Vérifiez les informations saisies."
                        : error.getDefaultMessage())
                .orElse("Vérifiez les informations saisies.");
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }
}
