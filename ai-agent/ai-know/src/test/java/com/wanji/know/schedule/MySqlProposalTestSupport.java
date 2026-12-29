package com.wanji.know.schedule;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskProposalMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 真实 MySQL 集成测试基座：本地 MySQL 创建专用测试库，手工装配 MyBatis-Plus + Spring 事务。
 *
 * <p>可通过 -Dproposal.mysql.url / -Dproposal.mysql.user / -Dproposal.mysql.password 覆盖。</p>
 */
final class MySqlProposalTestSupport implements AutoCloseable {

    private static final String HOST = System.getProperty("proposal.mysql.host", "127.0.0.1");
    private static final String PORT = System.getProperty("proposal.mysql.port", "3306");
    private static final String DB_NAME = System.getProperty("proposal.mysql.db", "ai_agent_nl_schedule_test");
    private static final String USER = System.getProperty("proposal.mysql.user", "root");
    private static final String PASSWORD = System.getProperty("proposal.mysql.password", "123456");
    private static final String PARAMS =
            "?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true"
                    + "&serverTimezone=Asia/Shanghai&rewriteBatchedStatements=true";

    private final DataSource dataSource;
    final JdbcTemplate jdbc;
    final TransactionTemplate tx;
    final AiScheduledTaskProposalMapper proposalMapper;
    final AiScheduledTaskMapper taskMapper;

    private MySqlProposalTestSupport() {
        this.dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver",
                serverUrl(DB_NAME), USER, PASSWORD);
        this.jdbc = new JdbcTemplate(dataSource);
        this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));

        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setEnvironment(new Environment("int-test",
                new SpringManagedTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        parseMapperXml(configuration, "mapper/know/AiScheduledTaskProposalMapper.xml");
        parseMapperXml(configuration, "mapper/know/AiScheduledTaskMapper.xml");
        SqlSessionFactory factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
        SqlSessionTemplate template = new SqlSessionTemplate(factory);
        this.proposalMapper = template.getMapper(AiScheduledTaskProposalMapper.class);
        this.taskMapper = template.getMapper(AiScheduledTaskMapper.class);
    }

    static boolean available() {
        try (Connection connection = DriverManager.getConnection(serverUrl(""), USER, PASSWORD)) {
            return connection.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    static MySqlProposalTestSupport open() {
        ensureDatabase();
        MySqlProposalTestSupport support = new MySqlProposalTestSupport();
        support.ensureMinimalSchema();
        support.reset();
        return support;
    }

    @Override
    public void close() {
        jdbc.execute("SELECT 1");
    }

    void reset() {
        jdbc.execute("DELETE FROM ai_scheduled_task_proposal");
        jdbc.execute("DELETE FROM ai_scheduled_task");
        jdbc.execute("DELETE FROM ai_chat_session");
        jdbc.execute("DELETE FROM sys_user");
    }

    void insertUser(long userId) {
        jdbc.update("INSERT INTO sys_user(user_id) VALUES (?)", userId);
    }

    long insertSession(long agentId, String userKey) {
        return insertAndReturnId(
                "INSERT INTO ai_chat_session(agent_id, title, user_key, source, deleted, create_time, update_time)"
                        + " VALUES (?, ?, ?, 'workbench', 0, NOW(), NOW())",
                agentId, "测试会话", userKey);
    }

    long insertTask(long userId, String userKey, long agentId, long sessionId, ScheduleSpec spec,
                    String state) {
        return insertAndReturnId(
                "INSERT INTO ai_scheduled_task(user_id, user_key, agent_id, session_id, spec_json, state,"
                        + " mode, next_run, create_time, update_time) VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW(), NOW())",
                userId, userKey, agentId, sessionId, spec.toJson(), state, spec.getMode());
    }

    long insertProposal(long userId, String userKey, long agentId, long sessionId, long messageId,
                        ScheduleSpec spec, String state, java.util.Date expireAt) {
        return insertAndReturnId(
                "INSERT INTO ai_scheduled_task_proposal(user_id, user_key, agent_id, session_id, message_id,"
                        + " spec_json, state, expire_at, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
                userId, userKey, agentId, sessionId, messageId, spec.toJson(), state,
                new java.sql.Timestamp(expireAt.getTime()));
    }

    long insertAndReturnId(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("未返回自增主键");
        }
        return key.longValue();
    }

    private void ensureMinimalSchema() {
        jdbc.execute("CREATE TABLE IF NOT EXISTS `sys_user` ("
                + "`user_id` bigint(20) NOT NULL, PRIMARY KEY (`user_id`)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        jdbc.execute("CREATE TABLE IF NOT EXISTS `ai_chat_session` ("
                + "`id` bigint(20) NOT NULL AUTO_INCREMENT,"
                + "`agent_id` bigint(20) DEFAULT NULL,"
                + "`title` varchar(255) DEFAULT NULL,"
                + "`user_key` varchar(64) DEFAULT NULL,"
                + "`source` varchar(32) DEFAULT NULL,"
                + "`deleted` bigint(20) DEFAULT '0',"
                + "`create_time` datetime DEFAULT NULL,"
                + "`update_time` datetime DEFAULT NULL,"
                + "PRIMARY KEY (`id`) USING BTREE"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        jdbc.execute("CREATE TABLE IF NOT EXISTS `ai_scheduled_task` ("
                + "`id` bigint(20) NOT NULL AUTO_INCREMENT,"
                + "`user_id` bigint(20) DEFAULT NULL,"
                + "`user_key` varchar(64) DEFAULT NULL,"
                + "`agent_id` bigint(20) DEFAULT NULL,"
                + "`session_id` bigint(20) DEFAULT NULL,"
                + "`spec_json` text,"
                + "`state` varchar(16) DEFAULT NULL,"
                + "`mode` varchar(16) DEFAULT NULL,"
                + "`next_run` datetime DEFAULT NULL,"
                + "`create_time` datetime DEFAULT NULL,"
                + "`update_time` datetime DEFAULT NULL,"
                + "PRIMARY KEY (`id`) USING BTREE"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        String migration = readMigrationSql();
        executeScript(jdbc, migration);
    }

    private static void ensureDatabase() {
        try (Connection connection = DriverManager.getConnection(serverUrl(""), USER, PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS `" + DB_NAME
                    + "` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        } catch (Exception e) {
            throw new IllegalStateException("创建测试库失败：" + e.getMessage(), e);
        }
    }

    private static void executeScript(JdbcTemplate jdbc, String sql) {
        for (String part : sql.split(";")) {
            String statement = part.replaceAll("(?m)^\\s*--.*$", "").trim();
            if (!statement.isEmpty()) {
                jdbc.execute(statement);
            }
        }
    }

    static String readMigrationSql() {
        Path path = locateProjectFile(Paths.get("offline", "sql-migrations", "ai_scheduled_task_proposal.sql"));
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("读取迁移脚本失败：" + e.getMessage(), e);
        }
    }

    static String extractCreateTable(String sql, String table) {
        String prefix = "CREATE TABLE IF NOT EXISTS `" + table + "`";
        int start = sql.indexOf(prefix);
        if (start < 0) {
            prefix = "CREATE TABLE `" + table + "`";
            start = sql.indexOf(prefix);
        }
        if (start < 0) {
            return "";
        }
        int end = sql.indexOf(';', start);
        String block = end < 0 ? sql.substring(start) : sql.substring(start, end + 1);
        return block.replaceAll("\\s+", " ").trim();
    }

    static Path locateProjectFile(Path relative) {
        List<Path> candidates = new ArrayList<>();
        Path cwd = Paths.get("").toAbsolutePath();
        for (Path p = cwd; p != null; p = p.getParent()) {
            candidates.add(p.resolve(relative));
            candidates.add(p.resolve("ai-agent").resolve(relative));
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("找不到项目文件：" + relative);
    }

    private static String serverUrl(String database) {
        return "jdbc:mysql://" + HOST + ":" + PORT + "/" + database + PARAMS;
    }

    private static void parseMapperXml(MybatisConfiguration configuration, String resource) {
        try (InputStream input = Resources.getResourceAsStream(resource)) {
            XMLMapperBuilder builder = new XMLMapperBuilder(input, configuration, resource,
                    configuration.getSqlFragments());
            builder.parse();
        } catch (Exception e) {
            throw new IllegalStateException("加载 Mapper XML 失败：" + resource, e);
        }
    }
}
