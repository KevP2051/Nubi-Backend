package com.numi.modules.auth.security;

import com.numi.common.exception.ErrorCode;
import com.numi.common.exception.ProblemDetailWriter;
import com.numi.common.exception.ProblemDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
@Slf4j
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemDetailWriter writer;

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {

        log.debug("Acceso denegado a {} {}", request.getMethod(), request.getRequestURI());

        ProblemDetail problem = ProblemDetails.of(
                ErrorCode.ACCESS_DENIED,
                "No tienes permiso para realizar esta operación.",
                request.getRequestURI());

        writer.write(response, problem);
    }
}
