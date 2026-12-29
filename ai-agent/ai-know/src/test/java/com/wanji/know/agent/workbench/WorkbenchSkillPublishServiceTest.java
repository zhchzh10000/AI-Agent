package com.wanji.know.agent.workbench;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.wanji.common.core.domain.entity.SysRole;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiWorkbenchSkill;
import com.wanji.know.domain.AiWorkbenchSkillFile;
import com.wanji.know.domain.AiWorkbenchSkillInstance;
import com.wanji.know.domain.AiWorkbenchSkillPublishLog;
import com.wanji.know.domain.AiWorkbenchSkillPublishRequest;
import com.wanji.know.mapper.AiWorkbenchSkillFileMapper;
import com.wanji.know.mapper.AiWorkbenchSkillInstanceMapper;
import com.wanji.know.mapper.AiWorkbenchSkillMapper;
import com.wanji.know.mapper.AiWorkbenchSkillPublishLogMapper;
import com.wanji.know.mapper.AiWorkbenchSkillPublishRequestMapper;
import com.wanji.system.mapper.SysDeptMapper;
import com.wanji.system.mapper.SysRoleMapper;
import com.wanji.system.mapper.SysUserMapper;
import com.wanji.system.mapper.SysUserRoleMapper;
import com.wanji.system.service.ISysConfigService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkbenchSkillPublishServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        for (Class<?> entity : List.of(
            AiWorkbenchSkill.class,
            AiWorkbenchSkillInstance.class,
            AiWorkbenchSkillPublishRequest.class,
            AiWorkbenchSkillPublishLog.class)) {
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }

    @Test
    void applyAndApprovePublishesSkillAndWritesLogs() {
        Fixture fixture = fixture();
        AiWorkbenchSkillInstance instance = instance("alice", 10L);
        AiWorkbenchSkill skill = skill(10L, "csv-e2e-skill", "alice", "PRIVATE", "NONE");
        fixture.whenInstance(instance);
        fixture.whenSkill(skill);
        when(fixture.requestMapper.selectOne(any())).thenReturn(null);
        when(fixture.skillMapper.selectCount(any())).thenReturn(0L);
        when(fixture.fileMapper.selectList(any())).thenReturn(List.of(skillFile()));
        AtomicReference<AiWorkbenchSkillPublishRequest> inserted = new AtomicReference<>();
        doAnswer(invocation -> {
            AiWorkbenchSkillPublishRequest request = invocation.getArgument(0);
            request.setId(100L);
            inserted.set(request);
            return 1;
        }).when(fixture.requestMapper).insert(any(AiWorkbenchSkillPublishRequest.class));
        when(fixture.skillMapper.selectById(10L)).thenReturn(skill);
        when(fixture.skillMapper.selectList(any())).thenReturn(List.of());

        Long requestId = fixture.service.apply("alice", 1L, "e2e", null);

        assertEquals(100L, requestId);
        AiWorkbenchSkillPublishRequest request = inserted.get();
        assertNotNull(request);
        assertEquals("bob", request.getAssignedReviewerUserKey());
        assertEquals("PENDING", request.getStatus());
        assertNotNull(request.getContentHash());
        assertEquals("PENDING", skill.getPublishStatus());

        when(fixture.requestMapper.selectById(100L)).thenReturn(request);
        fixture.service.review("admin", 100L, "APPROVE", "ok",
            "{\"hardcodedSecrets\":true}");

        assertEquals("PUBLIC", skill.getVisibility());
        assertEquals("APPROVED", skill.getPublishStatus());
        assertEquals("APPROVED", request.getStatus());
        assertEquals("admin", request.getReviewerUserKey());
    }

    @Test
    void approvalDisablesConflictingPrivateSkillAndRejectsItsPendingRequest() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "same-name", "alice", "PRIVATE", "NONE");
        fixture.whenInstance(instance("alice", 10L));
        fixture.whenSkill(skill);
        when(fixture.requestMapper.selectOne(any())).thenReturn(null);
        when(fixture.skillMapper.selectCount(any())).thenReturn(0L);
        when(fixture.fileMapper.selectList(any())).thenReturn(List.of(skillFile()));
        AtomicReference<AiWorkbenchSkillPublishRequest> inserted = new AtomicReference<>();
        doAnswer(invocation -> {
            AiWorkbenchSkillPublishRequest request = invocation.getArgument(0);
            request.setId(100L);
            inserted.set(request);
            return 1;
        }).when(fixture.requestMapper).insert(any(AiWorkbenchSkillPublishRequest.class));
        when(fixture.skillMapper.selectById(10L)).thenReturn(skill);

        fixture.service.apply("alice", 1L, "e2e", null);
        AiWorkbenchSkillPublishRequest request = inserted.get();

        AiWorkbenchSkill conflict = skill(20L, "same-name", "bob", "PRIVATE", "PENDING");
        AiWorkbenchSkillPublishRequest conflictRequest = new AiWorkbenchSkillPublishRequest();
        conflictRequest.setId(200L);
        conflictRequest.setSkillId(20L);
        conflictRequest.setApplicantUserKey("bob");
        conflictRequest.setStatus("PENDING");
        when(fixture.requestMapper.selectById(100L)).thenReturn(request);
        when(fixture.skillMapper.selectList(any())).thenReturn(List.of(conflict));
        when(fixture.requestMapper.selectList(any())).thenReturn(List.of(conflictRequest));

        fixture.service.review("admin", 100L, "APPROVE", "ok", null);

        assertEquals("REJECTED", conflict.getPublishStatus());
        assertEquals("REJECTED", conflictRequest.getStatus());
        assertEquals("PUBLIC", skill.getVisibility());
    }

    @Test
    void offlineRejectsWhenSameNamePrivateSkillExists() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "same-name", "alice", "PUBLIC", "APPROVED");
        fixture.whenInstance(instance("alice", 10L));
        fixture.whenSkill(skill);
        AiWorkbenchSkill conflict = skill(20L, "same-name", "bob", "PRIVATE", "NONE");
        when(fixture.skillMapper.selectOne(any())).thenReturn(conflict);

        ServiceException exception = assertThrows(ServiceException.class,
            () -> fixture.service.offline("alice", 1L, "需要更新"));
        assertEquals(true, exception.getMessage().contains("same-name"));
        assertEquals(true, exception.getMessage().contains("20"));
    }

    @Test
    void cancelWithdrawsPendingRequest() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "csv-e2e-skill", "alice", "PRIVATE", "PENDING");
        fixture.whenInstance(instance("alice", 10L));
        fixture.whenSkill(skill);
        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setId(100L);
        request.setSkillId(10L);
        request.setApplicantUserKey("alice");
        request.setStatus("PENDING");
        when(fixture.requestMapper.selectOne(any())).thenReturn(request);

        fixture.service.cancel("alice", 1L);

        assertEquals("CANCELLED", request.getStatus());
        assertEquals("NONE", skill.getPublishStatus());
    }

    @Test
    void reassignUpdatesAssignedReviewer() {
        Fixture fixture = fixture();
        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setId(100L);
        request.setSkillId(10L);
        request.setApplicantUserKey("alice");
        request.setAssignedReviewerUserKey("bob");
        request.setStatus("PENDING");
        when(fixture.requestMapper.selectById(100L)).thenReturn(request);

        fixture.service.reassign("admin", 100L, "carol", "load balance");

        assertEquals("carol", request.getAssignedReviewerUserKey());
    }

    @Test
    void exemptPublishMakesOwnPrivateSkillPublic() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "admin-private", "admin", "PRIVATE", "NONE");
        fixture.whenSkill(skill);
        when(fixture.requestMapper.selectOne(any())).thenReturn(null);
        when(fixture.skillMapper.selectCount(any())).thenReturn(0L);
        when(fixture.fileMapper.selectList(any())).thenReturn(List.of(skillFile()));
        when(fixture.skillMapper.selectList(any())).thenReturn(List.of());
        AtomicReference<AiWorkbenchSkillPublishRequest> inserted = new AtomicReference<>();
        doAnswer(invocation -> {
            AiWorkbenchSkillPublishRequest request = invocation.getArgument(0);
            request.setId(300L);
            inserted.set(request);
            return 1;
        }).when(fixture.requestMapper).insert(any(AiWorkbenchSkillPublishRequest.class));

        fixture.service.exemptPublish("admin", 10L, "内部工具");

        assertEquals("PUBLIC", skill.getVisibility());
        assertEquals("APPROVED", skill.getPublishStatus());
        assertNotNull(inserted.get());
        assertEquals("EXEMPT", inserted.get().getReviewMode());
        assertEquals("APPROVED", inserted.get().getStatus());
    }

    @Test
    void reviewRejectsSelfReview() {
        Fixture fixture = fixture();
        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setId(100L);
        request.setSkillId(10L);
        request.setApplicantUserKey("admin");
        request.setStatus("PENDING");
        when(fixture.requestMapper.selectById(100L)).thenReturn(request);

        ServiceException exception = assertThrows(ServiceException.class,
            () -> fixture.service.review("admin", 100L, "APPROVE", "ok", null));
        assertEquals(true, exception.getMessage().contains("禁止审核本人申请"));
    }

    @Test
    void reviewRejectsChangedContent() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "csv-e2e-skill", "alice", "PRIVATE", "PENDING");
        fixture.whenSkill(skill);
        AiWorkbenchSkillPublishRequest request = new AiWorkbenchSkillPublishRequest();
        request.setId(100L);
        request.setSkillId(10L);
        request.setApplicantUserKey("alice");
        request.setStatus("PENDING");
        request.setContentHash("stale-hash");
        when(fixture.requestMapper.selectById(100L)).thenReturn(request);
        when(fixture.fileMapper.selectList(any())).thenReturn(List.of(skillFile()));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> fixture.service.review("admin", 100L, "APPROVE", "ok", null));
        assertEquals(true, exception.getMessage().contains("内容已变化"));
    }

    @Test
    void offlineMovesPublicSkillBackToPrivateAndRemovesOtherInstances() {
        Fixture fixture = fixture();
        AiWorkbenchSkill skill = skill(10L, "csv-e2e-skill", "alice", "PUBLIC", "APPROVED");
        AiWorkbenchSkillInstance instance = instance("alice", 10L);
        fixture.whenInstance(instance);
        fixture.whenSkill(skill);
        when(fixture.requestMapper.selectOne(any())).thenReturn(null);

        fixture.service.offline("alice", 1L, "需要更新");

        assertEquals("PRIVATE", skill.getVisibility());
        assertEquals("OFFLINE", skill.getPublishStatus());
        assertEquals("alice", skill.getPublishedBy());
    }

    private Fixture fixture() {
        AiWorkbenchSkillMapper skillMapper = mock(AiWorkbenchSkillMapper.class);
        AiWorkbenchSkillFileMapper fileMapper = mock(AiWorkbenchSkillFileMapper.class);
        AiWorkbenchSkillInstanceMapper instanceMapper = mock(AiWorkbenchSkillInstanceMapper.class);
        AiWorkbenchSkillPublishRequestMapper requestMapper = mock(AiWorkbenchSkillPublishRequestMapper.class);
        AiWorkbenchSkillPublishLogMapper logMapper = mock(AiWorkbenchSkillPublishLogMapper.class);
        WorkbenchSkillService skillService = mock(WorkbenchSkillService.class);
        WorkbenchAdminGuard adminGuard = mock(WorkbenchAdminGuard.class);
        ISysConfigService sysConfigService = mock(ISysConfigService.class);
        SysUserMapper sysUserMapper = mock(SysUserMapper.class);
        SysDeptMapper sysDeptMapper = mock(SysDeptMapper.class);
        SysRoleMapper sysRoleMapper = mock(SysRoleMapper.class);
        SysUserRoleMapper sysUserRoleMapper = mock(SysUserRoleMapper.class);

        when(adminGuard.isSuperAdmin("admin")).thenReturn(true);
        when(adminGuard.isSuperAdmin("alice")).thenReturn(false);
        when(sysConfigService.selectConfigByKey(anyString())).thenReturn(null);
        SysRole reviewRole = new SysRole();
        reviewRole.setRoleId(2L);
        reviewRole.setRoleKey("review");
        reviewRole.setStatus("0");
        when(sysRoleMapper.selectRoleAll()).thenReturn(List.of(reviewRole));
        when(sysUserRoleMapper.selectUserIdsByRoleIds(any())).thenReturn(List.of(2L, 3L));
        SysUser bob = new SysUser();
        bob.setUserId(2L);
        bob.setUserName("bob");
        bob.setNickName("bob");
        bob.setDeptId(103L);
        bob.setStatus("0");
        bob.setDelFlag("0");
        bob.setRoles(List.of(reviewRole));
        when(sysUserMapper.selectUserById(2L)).thenReturn(bob);
        SysUser carol = new SysUser();
        carol.setUserId(3L);
        carol.setUserName("carol");
        carol.setNickName("carol");
        carol.setDeptId(104L);
        carol.setStatus("0");
        carol.setDelFlag("0");
        carol.setRoles(List.of(reviewRole));
        when(sysUserMapper.selectUserById(3L)).thenReturn(carol);
        when(sysUserMapper.selectUserById(1L)).thenReturn(null);

        WorkbenchProperties properties = new WorkbenchProperties();
        properties.getSkill().setPublishReviewRoleKeys("review");
        WorkbenchSkillPublishService service = new WorkbenchSkillPublishService(
            skillMapper, fileMapper, instanceMapper, requestMapper, logMapper,
            skillService, adminGuard, properties, sysConfigService,
            sysUserMapper, sysDeptMapper, sysRoleMapper, sysUserRoleMapper,
            new ObjectMapper());
        return new Fixture(service, skillMapper, fileMapper, instanceMapper, requestMapper, logMapper);
    }

    private static AiWorkbenchSkill skill(Long id, String name, String owner,
            String visibility, String publishStatus) {
        AiWorkbenchSkill skill = new AiWorkbenchSkill();
        skill.setId(id);
        skill.setName(name);
        skill.setDisplayName(name);
        skill.setDescription("test");
        skill.setSource("IMPORTED");
        skill.setVisibility(visibility);
        skill.setOwnerUserKey(owner);
        skill.setPublishStatus(publishStatus);
        skill.setStatus("active");
        skill.setDelFlag("0");
        skill.setVersion("0.1.0");
        return skill;
    }

    private static AiWorkbenchSkillInstance instance(String userKey, Long skillId) {
        AiWorkbenchSkillInstance instance = new AiWorkbenchSkillInstance();
        instance.setId(1L);
        instance.setUserKey(userKey);
        instance.setSkillId(skillId);
        instance.setEnabled(1);
        instance.setStatus("active");
        instance.setDelFlag("0");
        return instance;
    }

    private static AiWorkbenchSkillFile skillFile() {
        AiWorkbenchSkillFile file = new AiWorkbenchSkillFile();
        file.setSkillId(10L);
        file.setFilePath("/SKILL.md");
        file.setFileContent("hello");
        return file;
    }

    private record Fixture(WorkbenchSkillPublishService service,
            AiWorkbenchSkillMapper skillMapper,
            AiWorkbenchSkillFileMapper fileMapper,
            AiWorkbenchSkillInstanceMapper instanceMapper,
            AiWorkbenchSkillPublishRequestMapper requestMapper,
            AiWorkbenchSkillPublishLogMapper logMapper) {

        void whenSkill(AiWorkbenchSkill skill) {
            when(skillMapper.selectById(skill.getId())).thenReturn(skill);
        }

        void whenInstance(AiWorkbenchSkillInstance instance) {
            when(instanceMapper.selectById(instance.getId())).thenReturn(instance);
        }
    }
}
