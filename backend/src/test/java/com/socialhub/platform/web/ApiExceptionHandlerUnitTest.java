package com.socialhub.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import jakarta.validation.ConstraintViolationException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

class ApiExceptionHandlerUnitTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    private static void check(ProblemDetail p, HttpStatus status, String detail) {
        assertThat(p.getStatus()).isEqualTo(status.value());
        assertThat(p.getDetail()).isEqualTo(detail);
    }

    @Test
    void aDomainRuleBrokenIsAConflictWithItsMessage() {
        check(handler.domain(new DomainException("No se puede")), HttpStatus.CONFLICT, "No se puede");
    }

    @Test
    void aConcurrentChangeIsAConflictWithAFriendlyMessage() {
        check(handler.concurrent(new OptimisticLockingFailureException("x")), HttpStatus.CONFLICT,
                "Otro proceso ha cambiado este elemento a la vez. Vuelve a intentarlo.");
    }

    @Test
    void aMissingThingIsNotFound() {
        check(handler.notFound(new NotFoundException("No existe")), HttpStatus.NOT_FOUND, "No existe");
    }

    @Test
    void invalidInputIsABadRequest() {
        check(handler.invalid(new ConstraintViolationException("campo mal", Set.of())), HttpStatus.BAD_REQUEST, "campo mal");
        check(handler.badRequest(new IllegalArgumentException("argumento")), HttpStatus.BAD_REQUEST, "argumento");
    }
}
