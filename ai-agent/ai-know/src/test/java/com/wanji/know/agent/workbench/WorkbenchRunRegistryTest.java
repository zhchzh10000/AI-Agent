package com.wanji.know.agent.workbench;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkbenchRunRegistryTest {

    @Mock
    private WorkbenchAdminGuard adminGuard;

    @Mock
    private WorkbenchRunAuditService auditService;

    @Mock
    private WorkbenchProperties properties;

    private WorkbenchRunRegistry registry;

    @BeforeEach
    void setUp() {
        lenient().when(properties.getRunRetentionMinutes()).thenReturn(10);
        lenient().when(properties.getRunTimeoutMinutes()).thenReturn(30);
        lenient().when(properties.getStaleRunGraceMinutes()).thenReturn(2);
        registry = new WorkbenchRunRegistry(adminGuard, auditService, properties);
    }

    @Test
    void cancelsRunPastTimeoutAndGrace() {
        WorkbenchRunHandle handle = registry.create(1L, "admin");
        when(auditService.markStale(eq(handle.runId()), anyLong(), contains("自动取消"))).thenReturn(true);

        int cancelled = registry.cleanupStaleRuns(handle.startedAt() + 33 * 60_000L);

        assertEquals(1, cancelled);
        assertTrue(handle.isCancelled());
        assertEquals("CANCELLED", handle.status());
        assertNotNull(handle.finishedAt());
        verify(auditService).markStale(eq(handle.runId()), anyLong(), contains("自动取消"));
    }

    @Test
    void keepsRunInsideTimeoutWindow() {
        WorkbenchRunHandle handle = registry.create(1L, "admin");

        int cancelled = registry.cleanupStaleRuns(handle.startedAt() + 31 * 60_000L);

        assertEquals(0, cancelled);
        assertTrue(!handle.isCancelled());
        verify(auditService, never()).markStale(any(), anyLong(), any());
    }

    @Test
    void skipsRunAlreadyFinished() {
        WorkbenchRunHandle handle = registry.create(1L, "admin");
        registry.finish(handle.runId(), "DONE");

        int cancelled = registry.cleanupStaleRuns(handle.startedAt() + 100 * 60_000L);

        assertEquals(0, cancelled);
        assertEquals("DONE", handle.status());
        verify(auditService, never()).markStale(any(), anyLong(), any());
    }

    @Test
    void cancelsClientBoundRunWhenLeaseExpired() {
        lenient().when(properties.getDisconnectGraceSeconds()).thenReturn(300);
        WorkbenchRunHandle handle = registry.create(1L, "admin");

        int cancelled = registry.cleanupExpiredClientLeases(handle.startedAt() + 301_000L);

        assertEquals(1, cancelled);
        assertTrue(handle.isCancelled());
        verify(auditService).markCancelling(handle.runId());
    }

    @Test
    void skipsServerDrivenRunWhenLeaseExpired() {
        lenient().when(properties.getDisconnectGraceSeconds()).thenReturn(300);
        WorkbenchRunHandle handle = registry.create(1L, "admin", false);

        int cancelled = registry.cleanupExpiredClientLeases(handle.startedAt() + 301_000L);

        assertEquals(0, cancelled);
        assertTrue(!handle.isCancelled());
        verify(auditService, never()).markCancelling(handle.runId());
    }

    @Test
    void startupCleanupUsesConfiguredGrace() {
        when(properties.isStartupStaleCleanupEnabled()).thenReturn(true);
        when(properties.getStartupStaleRunGraceMinutes()).thenReturn(0);
        when(auditService.cancelStaleRuns(any(Date.class), contains("服务重启"))).thenReturn(2);

        registry.cleanupStaleRunsOnStartup();

        verify(auditService).cancelStaleRuns(any(Date.class), contains("服务重启"));
    }

    @Test
    void startupCleanupCanBeDisabled() {
        when(properties.isStartupStaleCleanupEnabled()).thenReturn(false);

        registry.cleanupStaleRunsOnStartup();

        verify(auditService, never()).cancelStaleRuns(any(), any());
    }
}
