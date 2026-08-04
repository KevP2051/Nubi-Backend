package com.numi.modules.auth.security;

import com.numi.common.exception.ErrorCode;
import com.numi.common.exception.ProblemDetailWriter;
import com.numi.common.exception.ProblemDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ProblemDetailWriter writer;

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {

        Object attribute = request.getAttribute(JwtAuthenticationFilter.TOKEN_ERROR_ATTRIBUTE);

        ErrorCode code;
        String detail;

        if (attribute instanceof InvalidTokenException tokenError) {
            code = tokenError.getErrorCode();
            detail = tokenError.getMessage();
        } else {
            code = ErrorCode.UNAUTHENTICATED;
            detail = "Esta operación requiere autenticación. Envía el header 'Authorization: Bearer <token>'.";
        }

        ProblemDetail problem = ProblemDetails.of(code, detail, request.getRequestURI());
        writer.write(response, problem);
    }
}
