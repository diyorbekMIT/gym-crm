package com.gym.workload.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TransactionLoggingFilterTest {

    private final TransactionLoggingFilter filter = new TransactionLoggingFilter();

    @Test
    void propagatesHeaderTransactionIdDuringRequestAndClearsItAfterward() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getHeader(TransactionLoggingFilter.TRANSACTION_ID_HEADER))
                .thenReturn("request-transaction");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/trainer-workload/trainer");
        when(response.getStatus()).thenReturn(200);
        FilterChain chain = (servletRequest, servletResponse) ->
                assertEquals("request-transaction", MDC.get(TransactionLoggingFilter.TRANSACTION_ID_MDC));

        filter.doFilterInternal(request, response, chain);

        assertNull(MDC.get(TransactionLoggingFilter.TRANSACTION_ID_MDC));
    }

    @Test
    void createsTransactionIdWhenHeaderIsMissing() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getHeader(TransactionLoggingFilter.TRANSACTION_ID_HEADER)).thenReturn(null);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/trainer-workload/trainer");
        when(response.getStatus()).thenReturn(200);
        FilterChain chain = (servletRequest, servletResponse) -> {
            String transactionId = MDC.get(TransactionLoggingFilter.TRANSACTION_ID_MDC);
            assertTrue(transactionId != null && !transactionId.isBlank());
        };

        filter.doFilterInternal(request, response, chain);

        assertNull(MDC.get(TransactionLoggingFilter.TRANSACTION_ID_MDC));
    }
}
