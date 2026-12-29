package com.wanji.know.agent.spike;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springaicommunity.agent.exec.LocalExecBackend;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.ShellTools;
import org.springaicommunity.agent.tools.SkillsTool;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 验证 spring-ai-agent-utils 的 1.1.8 fork 能在 ai-know 中加载并完成基本装配。
 */
class ForkSmokeTest {

	@Test
	void loadsAgentOfficeTools() throws Exception {
		Path workspace = Files.createTempDirectory("agent-fork-smoke");

		assertNotNull(SkillsTool.builder()
			.addSkill("demo", "demo skill", "# demo")
			.build());

		assertNotNull(FileSystemTools.builder().allowedDirectory(workspace).build());

		LocalExecBackend execBackend = LocalExecBackend.builder()
			.workingDirectory(workspace)
			.cleanEnvironment(true)
			.build();
		assertNotNull(ShellTools.builder().execBackend(execBackend).build());
	}

}
