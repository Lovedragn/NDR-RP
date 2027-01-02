package com.dellivery.ndr.controller;

import com.dellivery.ndr.cache.RedisScratchpadService;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthControllerTest {

    @Test
    void reportsUpWhenDatabaseAndRedisAreHealthy() throws Exception {
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        DataSource dataSource = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);

        when(redis.ping()).thenReturn(true);
        when(dataSource.getConnection()).thenReturn(conn);
        when(conn.prepareStatement("SELECT 1")).thenReturn(ps);
        when(ps.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true);

        HealthController controller = new HealthController(
                redis, dataSource, true, false, 5, "gemini-decision-2", "gemini-3.5-flash-lite", "", new BigDecimal("85.00"));
        Map<String, Object> body = controller.health();

        assertEquals("UP", body.get("status"));
        assertEquals("UP", body.get("database"));
        assertEquals("UP", body.get("redis"));
        assertEquals(true, body.get("redisPing"));
        assertFalse(body.containsKey("databaseError"));
    }

    @Test
    void reportsDownWhenDatabaseCheckFails() throws Exception {
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        DataSource dataSource = mock(DataSource.class);

        when(redis.ping()).thenReturn(false);
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        HealthController controller = new HealthController(
                redis, dataSource, false, false, 5, "gemini-decision-2", "gemini-3.5-flash-lite", "", new BigDecimal("85.00"));
        Map<String, Object> body = controller.health();

        assertEquals("DOWN", body.get("status"));
        assertEquals("DOWN", body.get("database"));
        assertEquals("DISABLED", body.get("redis"));
        assertTrue(String.valueOf(body.get("databaseError")).contains("Connection refused"));
    }

    @Test
    void staysUpWhenDatabaseIsUpAndRedisIsDisabledOrDown() throws Exception {
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        DataSource dataSource = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);

        when(redis.ping()).thenReturn(false);
        when(dataSource.getConnection()).thenReturn(conn);
        when(conn.prepareStatement("SELECT 1")).thenReturn(ps);
        when(ps.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true);

        HealthController controller = new HealthController(
                redis, dataSource, true, false, 5, "gemini-decision-2", "gemini-3.5-flash-lite", "", new BigDecimal("85.00"));
        Map<String, Object> body = controller.health();

        assertEquals("UP", body.get("status"));
        assertEquals("UP", body.get("database"));
        assertEquals("DOWN", body.get("redis"));
        assertEquals(false, body.get("redisPing"));
    }
}
