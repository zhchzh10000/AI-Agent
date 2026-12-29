package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiScheduledTaskProposal;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真实 MySQL 集成测试：行锁、事务回滚、并发状态迁移、pending 上限、清理批次与迁移一致性。
 *
 * <p>默认连接本地 MySQL（root/123456）的 ai_agent_nl_schedule_test 库；不可用时跳过。</p>
 */
class ScheduleProposalMySqlIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long USER_ID = 5L;
    private static final long AGENT_ID = 80L;
    private static final String USERNAME = "alice";

    @BeforeAll
    static void checkMysql() {
        Assumptions.assumeTrue(MySqlProposalTestSupport.available(),
                "本地 MySQL 不可用，跳过真实 MySQL 集成测试");
    }

    private MySqlProposalTestSupport support;
    private ScheduleProperties props;
    private ScheduleProposalStore store;
    private FakeScheduleService fakeService;

    @BeforeEach
    void setUp() {
        support = MySqlProposalTestSupport.open();
        support.insertUser(USER_ID);
        props = new ScheduleProperties();
        props.setWorkEnabled(true);
        props.setNlCreateEnabled(true);
        fakeService = new FakeScheduleService(support);
        store = new ScheduleProposalStore(support.proposalMapper, support.taskMapper, fakeService, props);
    }

    private ScheduleSpec spec(String title) {
        ScheduleSpec spec = new ScheduleSpec();
        spec.setTitle(title);
        spec.setPrompt("汇总昨天销售数据并生成报告");
        spec.setAgentId(AGENT_ID);
        spec.setMode(ScheduleMode.WORK);
        spec.setModelId(null);
        spec.setFrequency("daily");
        spec.setTime("09:00");
        spec.normalize();
        return spec;
    }

    private Date future() {
        return ScheduleTimeUtils.toDate(LocalDateTime.now(ZONE).plusHours(1), ZONE);
    }

    private Date past() {
        return ScheduleTimeUtils.toDate(LocalDateTime.now(ZONE).minusHours(1), ZONE);
    }

    private long count(String sql, Object... args) {
        Long n = support.jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("迁移与 init SQL 表结构一致，重复执行迁移幂等，索引可用于清理")
    void schemaConsistencyAndMigrationIdempotent() throws Exception {
        String migration = MySqlProposalTestSupport.readMigrationSql();
        String expected = MySqlProposalTestSupport.extractCreateTable(migration, "ai_scheduled_task_proposal");
        for (String initFile : List.of("offline/init/01-schema.sql", "docker/init/01-schema.sql")) {
            String content = Files.readString(
                    MySqlProposalTestSupport.locateProjectFile(Paths.get(initFile)), StandardCharsets.UTF_8);
            assertEquals(expected,
                    MySqlProposalTestSupport.extractCreateTable(content, "ai_scheduled_task_proposal"),
                    initFile + " 中草案表定义应与迁移脚本一致");
        }

        // 重复执行迁移脚本应幂等
        for (String part : migration.split(";")) {
            String statement = part.replaceAll("(?m)^\\s*--.*$", "").trim();
            if (!statement.isEmpty()) {
                support.jdbc.execute(statement);
            }
        }

        List<Map<String, Object>> createRows = support.jdbc.queryForList(
                "SHOW CREATE TABLE ai_scheduled_task_proposal");
        String createSql = String.valueOf(createRows.get(0).get("Create Table"));
        assertNotNull(createSql);
        assertTrue(createSql.contains("ENGINE=InnoDB"));
        assertTrue(createSql.contains("utf8mb4"));
        assertTrue(createSql.contains("ix_proposal_session"));
        assertTrue(createSql.contains("ix_proposal_user_state"));
        assertTrue(createSql.contains("ix_proposal_message"));
        assertTrue(createSql.contains("ix_proposal_state_expire"));

        List<Map<String, Object>> indexes = support.jdbc.queryForList(
                "SHOW INDEX FROM ai_scheduled_task_proposal WHERE Key_name = 'ix_proposal_state_expire'");
        List<String> columns = new ArrayList<>();
        for (Map<String, Object> index : indexes) {
            columns.add(String.valueOf(index.get("Column_name")));
        }
        assertEquals(List.of("state", "expire_at", "id"), columns);

        List<Map<String, Object>> explain = support.jdbc.queryForList(
                "EXPLAIN UPDATE ai_scheduled_task_proposal SET state = 'expired', update_time = NOW() "
                        + "WHERE state = 'pending' AND expire_at <= NOW() "
                        + "ORDER BY expire_at, id LIMIT 500");
        assertTrue(explain.size() == 1);
        assertEquals("ix_proposal_state_expire", String.valueOf(explain.get(0).get("key")));
    }

    @Test
    @DisplayName("并发确认同一草案：只创建一个任务和一个固定会话，另一次幂等返回")
    void concurrentConfirmCreatesSingleTask() throws Exception {
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        long proposalId = support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId, 300L,
                spec("并发确认"), ScheduleProposalState.PENDING, future());

        List<Object> raw = runConcurrently(2, index -> support.tx.execute(status ->
                store.confirmAndCreate(proposalId, USER_ID, USERNAME, LocalDateTime.now(ZONE))));
        List<ScheduleProposalStore.ConfirmTxResult> results = new ArrayList<>();
        for (Object item : raw) {
            results.add((ScheduleProposalStore.ConfirmTxResult) item);
        }

        long created = results.stream()
                .filter(r -> r.outcome() == ScheduleProposalStore.ConfirmOutcome.CREATED).count();
        long already = results.stream()
                .filter(r -> r.outcome() == ScheduleProposalStore.ConfirmOutcome.ALREADY_CONFIRMED).count();
        assertEquals(1, created);
        assertEquals(1, already);
        assertEquals(1, count("SELECT COUNT(*) FROM ai_scheduled_task"));
        assertEquals(2, count("SELECT COUNT(*) FROM ai_chat_session"));
        AiScheduledTaskProposal proposal = support.proposalMapper.selectById(proposalId);
        assertEquals(ScheduleProposalState.CONFIRMED, proposal.getState());
        assertNotNull(proposal.getTaskId());
    }

    @Test
    @DisplayName("确认与取消竞争：不覆盖 confirmed，状态与任务存在性一致")
    void confirmAndCancelRace() throws Exception {
        for (int round = 0; round < 5; round++) {
            support.reset();
            support.insertUser(USER_ID);
            long sessionId = support.insertSession(AGENT_ID, USERNAME);
            long proposalId = support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId,
                    300L + round, spec("竞争" + round), ScheduleProposalState.PENDING, future());

            List<Object> results = runConcurrently(2, index -> {
                if (index == 0) {
                    return support.tx.execute(status ->
                            store.confirmAndCreate(proposalId, USER_ID, USERNAME, LocalDateTime.now(ZONE)));
                }
                try {
                    return support.tx.execute(status ->
                            store.cancel(proposalId, USER_ID, LocalDateTime.now(ZONE)));
                } catch (ServiceException e) {
                    return null;
                }
            });

            AiScheduledTaskProposal proposal = support.proposalMapper.selectById(proposalId);
            long tasks = count("SELECT COUNT(*) FROM ai_scheduled_task");
            if (ScheduleProposalState.CONFIRMED.equals(proposal.getState())) {
                assertEquals(1, tasks, "confirmed 必须有且只有一个任务");
                assertEquals(proposal.getTaskId(), support.jdbc.queryForObject(
                        "SELECT id FROM ai_scheduled_task", Long.class));
            } else {
                assertEquals(ScheduleProposalState.CANCELLED, proposal.getState());
                assertEquals(0, tasks, "cancelled 不能留下任务");
            }
            assertTrue(results.size() == 2);
        }
    }

    @Test
    @DisplayName("过期草案确认：条件更新为 expired 并独立提交，不创建任务")
    void expiredConfirmCommitsExpiredState() {
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        long proposalId = support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId, 300L,
                spec("过期"), ScheduleProposalState.PENDING, past());

        ScheduleProposalStore.ConfirmTxResult result = support.tx.execute(status ->
                store.confirmAndCreate(proposalId, USER_ID, USERNAME, LocalDateTime.now(ZONE)));

        assertEquals(ScheduleProposalStore.ConfirmOutcome.EXPIRED, result.outcome());
        assertEquals(ScheduleProposalState.EXPIRED,
                support.proposalMapper.selectById(proposalId).getState());
        assertEquals(0, count("SELECT COUNT(*) FROM ai_scheduled_task"));

        // 再次确认维持 expired，不创建任务
        ScheduleProposalStore.ConfirmTxResult again = support.tx.execute(status ->
                store.confirmAndCreate(proposalId, USER_ID, USERNAME, LocalDateTime.now(ZONE)));
        assertEquals(ScheduleProposalStore.ConfirmOutcome.EXPIRED, again.outcome());
        assertEquals(0, count("SELECT COUNT(*) FROM ai_scheduled_task"));
    }

    @Test
    @DisplayName("创建中途失败：会话与任务全部回滚，草案保持 pending")
    void createFailureRollsBackAll() {
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        long proposalId = support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId, 300L,
                spec("回滚"), ScheduleProposalState.PENDING, future());
        fakeService.failAfterSession.set(true);

        try {
            support.tx.execute(status -> store.confirmAndCreate(proposalId, USER_ID, USERNAME,
                    LocalDateTime.now(ZONE)));
        } catch (ServiceException expected) {
            assertTrue(expected.getMessage().contains("模拟创建失败"));
        }

        assertEquals(1, count("SELECT COUNT(*) FROM ai_chat_session"), "不得残留新会话");
        assertEquals(0, count("SELECT COUNT(*) FROM ai_scheduled_task"), "不得残留任务");
        AiScheduledTaskProposal proposal = support.proposalMapper.selectById(proposalId);
        assertEquals(ScheduleProposalState.PENDING, proposal.getState());
        assertEquals(null, proposal.getTaskId());
    }

    @Test
    @DisplayName("并发提议：短事务用户行锁保证 pending 上限不被突破")
    void concurrentProposeRespectsPendingLimit() throws Exception {
        props.setMaxPendingProposalsPerUser(3);
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        LocalDateTime now = LocalDateTime.now(ZONE);

        List<Object> results = runConcurrently(10, index -> {
            try {
                return support.tx.execute(status -> store.createPending(USER_ID, USERNAME, AGENT_ID,
                        sessionId, 300L + index, spec("并发草案" + index), now));
            } catch (ServiceException e) {
                return e.getMessage();
            }
        });

        long success = results.stream().filter(r -> r instanceof AiScheduledTaskProposal).count();
        assertEquals(3, success);
        assertEquals(3, count("SELECT COUNT(*) FROM ai_scheduled_task_proposal WHERE state = 'pending'"));
        long rejected = results.stream().filter(r -> r instanceof String
                && String.valueOf(r).contains("待确认的定时任务草案过多")).count();
        assertEquals(7, rejected);
    }

    @Test
    @DisplayName("清理批量：每批不超过 500、幂等、confirmed 不被清理")
    void cleanupBatchesAreBoundedAndIdempotent() {
        props.setProposalCleanupBatchSize(500);
        props.setProposalTerminalRetentionDays(7);
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        LocalDateTime now = LocalDateTime.now(ZONE);
        Date expiredAt = ScheduleTimeUtils.toDate(now.minusDays(1), ZONE);
        Date oldTerminal = ScheduleTimeUtils.toDate(now.minusDays(8), ZONE);

        int expiredPending = 1200;
        int oldCancelled = 1200;
        List<Object[]> batches = new ArrayList<>();
        for (int i = 0; i < expiredPending; i++) {
            batches.add(new Object[]{USER_ID, USERNAME, AGENT_ID, sessionId, 300L + i,
                    spec("过期" + i).toJson(), ScheduleProposalState.PENDING,
                    new Timestamp(expiredAt.getTime()), new Timestamp(expiredAt.getTime()),
                    new Timestamp(expiredAt.getTime())});
        }
        support.jdbc.batchUpdate("INSERT INTO ai_scheduled_task_proposal(user_id, user_key, agent_id,"
                + " session_id, message_id, spec_json, state, expire_at, create_time, update_time)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", batches);
        batches.clear();
        for (int i = 0; i < oldCancelled; i++) {
            batches.add(new Object[]{USER_ID, USERNAME, AGENT_ID, sessionId, 9000L + i,
                    spec("取消" + i).toJson(), ScheduleProposalState.CANCELLED,
                    new Timestamp(oldTerminal.getTime()), new Timestamp(oldTerminal.getTime()),
                    new Timestamp(oldTerminal.getTime())});
        }
        support.jdbc.batchUpdate("INSERT INTO ai_scheduled_task_proposal(user_id, user_key, agent_id,"
                + " session_id, message_id, spec_json, state, expire_at, create_time, update_time)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", batches);
        support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId, 1L, spec("确认保留"),
                ScheduleProposalState.CONFIRMED, ScheduleTimeUtils.toDate(now.minusDays(30), ZONE));

        int totalExpired = 0;
        while (true) {
            int rows = store.expireOneBatch(now);
            assertTrue(rows <= 500, "单批不得超过 500");
            totalExpired += rows;
            if (rows == 0) {
                break;
            }
        }
        assertEquals(expiredPending, totalExpired);
        assertEquals(0, count("SELECT COUNT(*) FROM ai_scheduled_task_proposal WHERE state = 'pending'"));

        int totalDeleted = 0;
        while (true) {
            int rows = store.deleteOneBatch(now);
            assertTrue(rows <= 500, "单批不得超过 500");
            totalDeleted += rows;
            if (rows == 0) {
                break;
            }
        }
        assertEquals(oldCancelled, totalDeleted);
        assertEquals(1, count("SELECT COUNT(*) FROM ai_scheduled_task_proposal WHERE state = 'confirmed'"));
        assertEquals(expiredPending, count(
                "SELECT COUNT(*) FROM ai_scheduled_task_proposal WHERE state = 'expired'"));
        // 多实例重复清理幂等
        assertEquals(0, store.expireOneBatch(now));
        assertEquals(0, store.deleteOneBatch(now));
    }

    @Test
    @DisplayName("分页与长内容：110 条草案游标分页完整覆盖，30 条 8000 字符 prompt 完整返回")
    void paginationCoversAllAndKeepsFullPrompt() {
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        Date expireAt = future();
        String longPrompt = "长".repeat(8000);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 110; i++) {
            ScheduleSpec spec = spec("分页" + i);
            if (i < 30) {
                spec.setPrompt(longPrompt);
            }
            rows.add(new Object[]{USER_ID, USERNAME, AGENT_ID, sessionId, 1000L + i,
                    spec.toJson(), ScheduleProposalState.PENDING, new Timestamp(expireAt.getTime()),
                    new Timestamp(expireAt.getTime()), new Timestamp(expireAt.getTime())});
        }
        support.jdbc.batchUpdate("INSERT INTO ai_scheduled_task_proposal(user_id, user_key, agent_id,"
                + " session_id, message_id, spec_json, state, expire_at, create_time, update_time)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", rows);

        Set<Long> seen = new HashSet<>();
        Long beforeId = null;
        int pages = 0;
        int maxPromptLength = 0;
        AiScheduledTaskProposalMapper mapper = support.proposalMapper;
        while (true) {
            List<AiScheduledTaskProposal> page = mapper.selectPageBySession(USER_ID, sessionId,
                    beforeId, 31);
            boolean hasMore = page.size() > 30;
            if (hasMore) {
                page = page.subList(0, 30);
            }
            for (AiScheduledTaskProposal row : page) {
                seen.add(row.getId());
                maxPromptLength = Math.max(maxPromptLength,
                        ScheduleSpec.fromJson(row.getSpecJson()).getPrompt().length());
            }
            pages++;
            if (!hasMore) {
                break;
            }
            beforeId = page.get(page.size() - 1).getId();
        }
        assertEquals(110, seen.size());
        assertEquals(4, pages);
        assertEquals(8000, maxPromptLength);
    }

    @Test
    @DisplayName("锁顺序：确认与提议并发不产生死锁，均在超时内完成")
    void confirmAndProposeConcurrentNoDeadlock() throws Exception {
        long sessionId = support.insertSession(AGENT_ID, USERNAME);
        long proposalId = support.insertProposal(USER_ID, USERNAME, AGENT_ID, sessionId, 300L,
                spec("锁顺序"), ScheduleProposalState.PENDING, future());
        LocalDateTime now = LocalDateTime.now(ZONE);
        fakeService.delayMillis = 50L;

        List<Object> results = runConcurrently(6, index -> {
            try {
                if (index % 2 == 0) {
                    return support.tx.execute(status ->
                            store.confirmAndCreate(proposalId, USER_ID, USERNAME, now));
                }
                return support.tx.execute(status -> store.createPending(USER_ID, USERNAME, AGENT_ID,
                        sessionId, 800L + index, spec("锁顺序草案" + index), now));
            } catch (Exception e) {
                return e.getMessage();
            }
        }, 15);

        assertEquals(6, results.size());
        assertEquals(1, count("SELECT COUNT(*) FROM ai_scheduled_task"));
    }

    private List<Object> runConcurrently(int threads, IndexedTask task) throws Exception {
        return runConcurrently(threads, task, 15);
    }

    private List<Object> runConcurrently(int threads, IndexedTask task, int timeoutSeconds)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.run(index);
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get(timeoutSeconds, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @FunctionalInterface
    private interface IndexedTask {
        Object run(int index) throws Exception;
    }

    /** 测试替身：在同一 Spring 事务内插入会话与任务，用于验证回滚与并发。 */
    private static final class FakeScheduleService implements ScheduleCreator {

        private final MySqlProposalTestSupport support;
        private final AtomicBoolean failAfterSession = new AtomicBoolean(false);
        private final AtomicInteger creates = new AtomicInteger();
        private volatile long delayMillis;

        private FakeScheduleService(MySqlProposalTestSupport support) {
            this.support = support;
        }

        @Override
        public Long create(Long userId, String username, ScheduleSpec spec) {
            creates.incrementAndGet();
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            long sessionId = support.insertSession(spec.getAgentId(), username);
            if (failAfterSession.get()) {
                throw new ServiceException("模拟创建失败");
            }
            return support.insertTask(userId, username, spec.getAgentId(), sessionId, spec,
                    ScheduleTaskState.ENABLED);
        }
    }
}
