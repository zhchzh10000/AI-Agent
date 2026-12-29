package com.wanji.web.controller.know;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.framework.web.exception.GlobalExceptionHandler;
import com.wanji.framework.web.service.ApiKeyService;
import com.wanji.framework.web.service.PermissionService;
import com.wanji.framework.web.service.TokenService;
import com.wanji.know.agent.workbench.WorkbenchSkillPublishService;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
    WorkbenchSkillController.class,
    WorkbenchSkillPublishController.class,
    WorkbenchAdminSkillController.class,
    WorkbenchSkillPublishAdminController.class
}, properties = {"token.header=Authorization"})
@AutoConfigureMockMvc(addFilters = false)
@Import({PermissionService.class, GlobalExceptionHandler.class,
    WorkbenchSkillPermissionTest.MethodSecurityTestConfig.class})
class WorkbenchSkillPermissionTest {

    private static final String USER = "test-user";

    private static final String BASE = "/know/agent/workbench";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private WorkbenchSkillService skillService;

    @MockBean
    private WorkbenchSkillPublishService publishService;

    @MockBean
    private RedisCache redisCache;

    @MockBean
    private ApiKeyService apiKeyService;

    @MockBean
    private TokenService tokenService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listSkillsRequiresUsePermission() throws Exception {
        authenticate(Set.of());
        mockMvc.perform(get(BASE + "/skills"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use"));
        when(skillService.listSkills(USER)).thenReturn(List.of());
        mockMvc.perform(get(BASE + "/skills"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void importRequiresUseAndImportPermission() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "skill.zip", "application/zip", new byte[] {1, 2, 3});

        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(multipart(BASE + "/skills/import").file(file))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:import"));
        when(skillService.importSkill(eq(USER), any(), any())).thenReturn(1L);
        mockMvc.perform(multipart(BASE + "/skills/import").file(file))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void deleteRequiresUseAndDeletePermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(delete(BASE + "/skills/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:delete"));
        mockMvc.perform(delete(BASE + "/skills/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void publishApplyRequiresUseAndApplyPermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(post(BASE + "/skills/1/publish-apply")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\",\"reviewerUserKey\":\"bob\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:publish:apply"));
        when(publishService.apply(eq(USER), eq(1L), any(), any())).thenReturn(10L);
        mockMvc.perform(post(BASE + "/skills/1/publish-apply")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\",\"reviewerUserKey\":\"bob\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void offlineRequiresUseAndOfflinePermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(post(BASE + "/skills/1/offline")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:publish:offline"));
        mockMvc.perform(post(BASE + "/skills/1/offline")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void renameRequiresUseAndImportPermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(put(BASE + "/skills/1/rename")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"new-name\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:import"));
        mockMvc.perform(put(BASE + "/skills/1/rename")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"new-name\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void adminReviewQueueRequiresUseAndReviewPermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(get(BASE + "/admin/skill-publish"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:publish:review"));
        when(publishService.adminList(eq(USER), any(), anyBoolean(), any(), any(), anyLong(), anyLong()))
            .thenReturn(new Page<>(1, 10));
        mockMvc.perform(get(BASE + "/admin/skill-publish"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void reviewRequiresUseAndReviewPermission() throws Exception {
        authenticate(Set.of("know:workbench:use"));
        mockMvc.perform(put(BASE + "/admin/skill-publish/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"APPROVE\",\"comment\":\"ok\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use", "know:workbench:skill:publish:review"));
        mockMvc.perform(put(BASE + "/admin/skill-publish/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"APPROVE\",\"comment\":\"ok\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void adminSkillListRequiresUsePermission() throws Exception {
        authenticate(Set.of());
        mockMvc.perform(get(BASE + "/admin/skills"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        authenticate(Set.of("know:workbench:use"));
        when(skillService.adminList(USER)).thenReturn(List.of());
        mockMvc.perform(get(BASE + "/admin/skills"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));
    }

    private static void authenticate(Set<String> permissions) {
        SysUser user = new SysUser();
        user.setUserId(100L);
        user.setDeptId(103L);
        user.setUserName(USER);
        user.setNickName(USER);
        user.setStatus("0");
        user.setDelFlag("0");
        LoginUser loginUser = new LoginUser(user, permissions);
        loginUser.setUserId(100L);
        loginUser.setDeptId(103L);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(loginUser, null, List.of()));
    }

    @TestConfiguration
    @EnableMethodSecurity(prePostEnabled = true)
    static class MethodSecurityTestConfig {
    }
}
