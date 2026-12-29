# 外部技能目录

本目录会只读挂载到容器的 `/opt/ai-agent/skills`。

把 `ppt-master` 整个目录复制到此处：

```bash
cp -a /path/to/ppt-master external-skills/ppt-master
chmod -R a+rX external-skills/ppt-master
chmod -R a-w external-skills/ppt-master
```

确认结构：

```text
external-skills/ppt-master/SKILL.md
```

然后重启 backend：

```bash
docker compose restart backend
```

后端会把 `ppt-master` 注册为 `EXTERNAL` 技能，默认不自动开启，需要在「技能管理 → 我的技能」中手动开启。
