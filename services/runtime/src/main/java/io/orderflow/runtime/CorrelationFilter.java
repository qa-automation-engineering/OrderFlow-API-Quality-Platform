package io.orderflow.runtime;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.stereotype.Component;
import org.slf4j.MDC;
import java.util.UUID;
import java.io.IOException;
@Component
public class CorrelationFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException, IOException {
        UUID id;
        try { id=UUID.fromString(request.getHeader("X-Correlation-ID")); } catch(RuntimeException ex) { id=UUID.randomUUID(); }
        request.setAttribute("correlationId",id); response.setHeader("X-Correlation-ID",id.toString());
        try(MDC.MDCCloseable ignored=MDC.putCloseable("correlationId",id.toString())) { chain.doFilter(request,response); }
    }
}
