package com.enterprise.rag.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class HealthCheckServiceTest {

    @Test
    void checkHealth_whenAllUp_returnsUp() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(conn);
        when(conn.isValid(2)).thenReturn(true);

        HealthCheckService service = new HealthCheckService(
                dataSource, "pc-key", "enterprise-rag", "ai-key",
                "https://example.com", "gemini-3.5-flash-lite", "gemini-embedding-001"
        ) {
            @Override
            protected ComponentStatus checkPinecone() {
                return new ComponentStatus("UP", true, "Pinecone Ready");
            }

            @Override
            protected ComponentStatus checkLlm() {
                return new ComponentStatus("UP", true, "LLM Reachable");
            }
        };

        Map<String, Object> result = service.checkHealth();
        assertEquals("UP", result.get("status"));
    }

    @Test
    void checkHealth_whenVectorOrLlmDown_returnsDegraded() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(conn);
        when(conn.isValid(2)).thenReturn(true);

        HealthCheckService service = new HealthCheckService(
                dataSource, "", "enterprise-rag", "ai-key",
                "https://example.com", "gemini-3.5-flash-lite", "gemini-embedding-001"
        ) {
            @Override
            protected ComponentStatus checkLlm() {
                return new ComponentStatus("UP", true, "LLM Reachable");
            }
        };

        Map<String, Object> result = service.checkHealth();
        assertEquals("DEGRADED", result.get("status"));
    }

    @Test
    void checkHealth_whenDatabaseDown_returnsDown() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        HealthCheckService service = new HealthCheckService(
                dataSource, "", "enterprise-rag", "",
                "https://example.com", "gemini-3.5-flash-lite", "gemini-embedding-001"
        );

        Map<String, Object> result = service.checkHealth();
        assertEquals("DOWN", result.get("status"));
    }
}
