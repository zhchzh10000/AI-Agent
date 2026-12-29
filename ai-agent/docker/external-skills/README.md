# 外部技能目录

本目录只读挂载到容器：

```text
/opt/ai-agent/skills
```

每个一级子目录必须包含 `SKILL.md`，例如：

```text
external-skills/
└── ppt-master/
    ├── SKILL.md
    ├── scripts/
    ├── workflows/
    ├── references/
    └── templates/
```

推荐权限：

```bash
chmod -R a+rX /path/to/external-skills
chmod -R a-w /path/to/external-skills
```

后端启动时会扫描该目录，把技能注册为 `EXTERNAL` 来源：

- 文件不写入 `ai_workbench_skill_file`；
- 用户实例使用软链接指向共享目录，不会为每个用户复制整个技能包；
- 外部技能默认不自动开启，需要用户在「我的技能」中手动开启；
- 外部技能默认视为产文件技能；不产文件的技能可在 `SKILL.md` frontmatter 中设置 `produces-files: false`；
- 页面不允许卸载外部技能；移除目录并重启后端后，技能会被标记为 `disabled`；

`ppt-master` 放置方式（在 `ai-agent/docker` 目录执行）：

```bash
cp -a /path/to/ppt-master external-skills/ppt-master
```

或直接设置 `.env`：

```text
EXTERNAL_SKILLS_DIR=/data/ai-agent/skills
```

当前后端镜像已补充 `PyYAML`、`XlsxWriter`、`skia-pathops`、`uharfbuzz`，可支持 PPT Master 的核心 SVG → PPTX 链路。
