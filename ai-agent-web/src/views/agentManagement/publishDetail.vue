<template>
  <div class="skill-publish-doc" v-loading="loading">
    <template v-if="notFound">
      <div class="spd-not-found">
        <h1>404</h1>
        <p>页面不存在或智能体已下线</p>
      </div>
    </template>

    <template v-else-if="detail">
      <header class="spd-hero">
        <div class="spd-hero-inner">
          <div class="spd-hero-main">
            <span class="spd-hero-badge">智能体接入说明</span>
            <h1 class="spd-hero-title">{{ detail.name || '智能体' }}</h1>
            <p v-if="heroDesc" class="spd-hero-desc">{{ heroDesc }}</p>
            <div v-if="heroMetaItems.length" class="spd-hero-meta-row">
              <span v-for="(item, idx) in heroMetaItems" :key="item.key" class="spd-hero-meta-item">
                <span v-if="idx > 0" class="spd-hero-meta-dot" />
                {{ item.label }}
              </span>
            </div>
          </div>
          <div class="spd-hero-aside">
            <div class="spd-hero-card">
              <p class="spd-hero-card-label">接入方式</p>
              <p class="spd-hero-card-value">页面 + API</p>
              <p class="spd-hero-card-hint">一次发布，两种使用方式</p>
            </div>
          </div>
        </div>
      </header>

      <div class="spd-layout">
        <aside class="spd-toc">
          <p class="spd-toc-title">目录</p>
          <nav class="spd-toc-nav">
            <a href="#agent-desc" class="spd-toc-link">1. 智能体描述</a>
            <a href="#page-access" class="spd-toc-link">2. 页面接入</a>
            <a href="#page-link" class="spd-toc-link spd-toc-sub">访问链接</a>
            <a href="#api-access" class="spd-toc-link">3. API 接入</a>
            <a href="#api-auth" class="spd-toc-link spd-toc-sub">3.1 正常接入</a>
            <a href="#api-auth-login" class="spd-toc-link spd-toc-sub spd-toc-sub2">登录鉴权</a>
            <a href="#api-auth-kb" class="spd-toc-link spd-toc-sub spd-toc-sub2">补充录入</a>
            <a href="#api-auth-text" class="spd-toc-link spd-toc-sub spd-toc-sub2">TEXT 录入</a>
            <a href="#api-auth-text-update" class="spd-toc-link spd-toc-sub spd-toc-sub2">TEXT 更新</a>
            <a href="#api-auth-text-delete" class="spd-toc-link spd-toc-sub spd-toc-sub2">TEXT 删除</a>
            <a href="#api-auth-text-status" class="spd-toc-link spd-toc-sub spd-toc-sub2">TEXT 状态查询</a>
            <a href="#api-auth-send" class="spd-toc-link spd-toc-sub spd-toc-sub2">非流式问答</a>
            <a href="#api-auth-feedback" class="spd-toc-link spd-toc-sub spd-toc-sub2">提交反馈</a>
            <a href="#api-anon" class="spd-toc-link spd-toc-sub">3.2 免登接入</a>
            <a href="#api-anon-send" class="spd-toc-link spd-toc-sub spd-toc-sub2">非流式问答</a>
            <a href="#api-anon-feedback" class="spd-toc-link spd-toc-sub spd-toc-sub2">提交反馈</a>
            <a href="#api-anon-crm" class="spd-toc-link spd-toc-sub spd-toc-sub2">CRM 工单反查</a>
          </nav>
        </aside>

        <main class="spd-main">
          <section id="agent-desc" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">01</span>
              <h2 class="spd-section-title">智能体描述</h2>
            </div>
            <dl class="spd-info-grid">
              <div class="spd-info-item">
                <dt>智能体名称</dt>
                <dd>{{ detail.name || '—' }}</dd>
              </div>
              <div class="spd-info-item">
                <dt>唯一标识 uniqueKey</dt>
                <dd><code>{{ detail.uniqueKey || '—' }}</code></dd>
              </div>
              <div class="spd-info-item spd-info-full">
                <dt>简介</dt>
                <dd>{{ detail.description || '暂无简介' }}</dd>
              </div>
            </dl>
          </section>

          <section id="page-access" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">02</span>
              <h2 class="spd-section-title">页面接入</h2>
            </div>
            <p class="spd-lead">在浏览器中打开公开聊天页，无需登录即可对话（试运营反馈等部分能力需登录）。</p>
            <div id="page-link" class="spd-link-card">
              <p class="spd-link-label">访问链接</p>
              <code class="spd-link-url">{{ pageFullUrl }}</code>
              <div class="spd-link-actions">
                <el-button size="small" @click="copyText(pageFullUrl)">复制</el-button>
                <el-button size="small" type="primary" @click="openPage">打开页面</el-button>
              </div>
            </div>
          </section>

          <section id="api-access" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">03</span>
              <h2 class="spd-section-title">API 接入</h2>
            </div>
            <p class="spd-lead">
              API 接入分为<strong>正常接入</strong>与<strong>免登接入</strong>两种模式。正常接入需先登录获取 Token，适用于平台账号体系、知识库补充录入与 TEXT 文档录入；免登接入无需 Token，适用于 CRM 等外部系统按工单对接。
            </p>

            <!-- 3.1 正常接入 -->
            <div id="api-auth" class="spd-api-group">
              <div class="spd-api-group-head">
                <h3 class="spd-api-group-title">3.1 正常接入</h3>
                <span class="spd-endpoint-badge spd-endpoint-badge-auth">需登录 Token</span>
              </div>
              <p class="spd-api-group-desc">推荐调用顺序：登录鉴权 → 非流式问答 →（可选）补充录入 / TEXT 录入 / 提交反馈。除登录外，其余接口 Header 需携带 <code>Authorization: Bearer {token}</code>。</p>

              <div id="api-auth-login" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.1</span>
                    <h4 class="spd-endpoint-name">登录鉴权</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-open">无需 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ loginFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(loginFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">使用平台账号获取 Token，仅需用户名与密码，无需验证码。</p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>username</td><td>Body</td><td>是</td><td>平台用户名</td></tr>
                    <tr><td>password</td><td>Body</td><td>是</td><td>平台密码</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ loginExample }}</pre>
                <pre class="spd-code spd-code-light">{{ loginResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="testToken" class="spd-token-chip">Token 已获取</span>
                  </div>
                  <div class="spd-test-form">
                    <el-input v-model="apiTest.login.username" size="small" placeholder="用户名" class="spd-test-input" />
                    <el-input v-model="apiTest.login.password" size="small" type="password" placeholder="密码" show-password class="spd-test-input" />
                    <el-button type="primary" size="small" :loading="apiTest.login.loading" @click="testLogin">发送请求</el-button>
                  </div>
                  <div v-if="apiTest.login.result" class="spd-test-result" :class="testResultClass(apiTest.login.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.login.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.login.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-kb" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.2</span>
                    <h4 class="spd-endpoint-name">补充录入</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ kbSupplementFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(kbSupplementFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">将问答内容补充录入智能体绑定的知识库（TEXT 文档，走审核流程）。需先完成登录，并在问答后取得 <code>sessionId</code>、<code>messageId</code>。</p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>agentId</td><td>Body</td><td>是</td><td>智能体 ID</td></tr>
                    <tr><td>sessionId</td><td>Body</td><td>是</td><td>会话 ID</td></tr>
                    <tr><td>messageId</td><td>Body</td><td>是</td><td>助手消息 ID；手动录入传 <code>0</code></td></tr>
                    <tr><td>knowledgeId</td><td>Body</td><td>是</td><td>目标知识库 ID</td></tr>
                    <tr><td>title</td><td>Body</td><td>是</td><td>文档标题</td></tr>
                    <tr><td>docType</td><td>Body</td><td>是</td><td>文档类型，补充录入固定为 <code>text</code></td></tr>
                    <tr><td>contentPlain</td><td>Body</td><td>是</td><td>正文纯文本</td></tr>
                    <tr><td>contentFormatted</td><td>Body</td><td>否</td><td>富文本 HTML</td></tr>
                    <tr><td>questionText</td><td>Body</td><td>否</td><td>关联的用户问题</td></tr>
                    <tr><td>versionOrder</td><td>Body</td><td>否</td><td>回答版本序号，默认 0</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ kbSupplementExample }}</pre>
                <pre class="spd-code spd-code-light">{{ kbSupplementResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>sessionId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.kbSupplement.sessionId" size="small" placeholder="问答返回的 sessionId" />
                    </div>
                    <div class="spd-test-field">
                      <label>messageId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.kbSupplement.messageId" size="small" placeholder="助手 messageId" />
                    </div>
                    <div class="spd-test-field">
                      <label>knowledgeId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.kbSupplement.knowledgeId" size="small" placeholder="知识库 ID" />
                    </div>
                    <div class="spd-test-field">
                      <label>title <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.kbSupplement.title" size="small" placeholder="文档标题" />
                    </div>
                    <div class="spd-test-field">
                      <label>contentPlain <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.kbSupplement.contentPlain" type="textarea" :rows="3" size="small" placeholder="正文内容" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.kbSupplement.loading" :disabled="!testToken" @click="testKbSupplement">提交补充录入</el-button>
                  </div>
                  <div v-if="apiTest.kbSupplement.result" class="spd-test-result" :class="testResultClass(apiTest.kbSupplement.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.kbSupplement.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.kbSupplement.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-text" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.3</span>
                    <h4 class="spd-endpoint-name">TEXT 录入</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ textDocFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(textDocFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">
                    向指定二级知识库直接新增 TEXT 文档（与管理端「添加文章」同源接口）。请求体为<strong>文档数组</strong>，可一次提交多篇。
                    与「补充录入」的区别：本接口不依赖会话/问答消息，直接写入知识库；需先登录，且 <code>knowledgeId</code> 必须为二级知识库。
                    提交后异步解析入库：需审核用户进入待审核，免审用户直接可用。
                  </p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>（Body 根）</td><td>Body</td><td>是</td><td>JSON 数组，每项为一篇文档</td></tr>
                    <tr><td>knowledgeId</td><td>Body[]</td><td>是</td><td>目标知识库 ID（必须为 level=2）</td></tr>
                    <tr><td>title</td><td>Body[]</td><td>是</td><td>文档标题，不超过 100 字</td></tr>
                    <tr><td>docType</td><td>Body[]</td><td>是</td><td>固定为 <code>text</code></td></tr>
                    <tr><td>contentPlain</td><td>Body[]</td><td>是</td><td>正文纯文本（检索与 embedding 使用）</td></tr>
                    <tr><td>contentFormatted</td><td>Body[]</td><td>否</td><td>富文本 HTML 或 Markdown；不传时后端用 contentPlain 赋值</td></tr>
                    <tr><td>tags</td><td>Body[]</td><td>否</td><td>关键词数组，如 <code>["政策","报销"]</code></td></tr>
                    <tr><td>attachments</td><td>Body[]</td><td>否</td><td>附件路径，多个用分号 <code>;</code> 分隔</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ textDocExample }}</pre>
                <pre class="spd-code spd-code-light">{{ textDocResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>knowledgeId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textDoc.knowledgeId" size="small" placeholder="二级知识库 ID" />
                    </div>
                    <div class="spd-test-field">
                      <label>title <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textDoc.title" size="small" placeholder="文档标题" />
                    </div>
                    <div class="spd-test-field">
                      <label>tags <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.textDoc.tags" size="small" placeholder="关键词，逗号分隔，如：政策,报销" />
                    </div>
                    <div class="spd-test-field">
                      <label>contentPlain <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textDoc.contentPlain" type="textarea" :rows="3" size="small" placeholder="正文纯文本" />
                    </div>
                    <div class="spd-test-field">
                      <label>contentFormatted <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.textDoc.contentFormatted" type="textarea" :rows="3" size="small" placeholder="不填则后端用 contentPlain 赋值" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.textDoc.loading" :disabled="!testToken" @click="testTextDoc">提交 TEXT 录入</el-button>
                  </div>
                  <div v-if="apiTest.textDoc.result" class="spd-test-result" :class="testResultClass(apiTest.textDoc.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.textDoc.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.textDoc.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-text-update" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.4</span>
                    <h4 class="spd-endpoint-name">TEXT 更新</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-put">PUT</span>
                    <code class="spd-endpoint-url">{{ textUpdateFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(textUpdateFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">
                    更新已有的 TEXT 文档（复用管理端「编辑文章」同源接口），<code>id</code> 取自「TEXT 录入」返回的 <code>data</code> 数组。
                    仅传需要改的字段：标题/正文/标签/附件；正文变更会同步到 ES 检索。待审账号编辑走审核，审核通过后生效。
                  </p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>id</td><td>Path</td><td>是</td><td>文档 ID（TEXT 录入返回）</td></tr>
                    <tr><td>title</td><td>Body</td><td>否</td><td>文档标题，不超过 100 字</td></tr>
                    <tr><td>contentPlain</td><td>Body</td><td>否</td><td>正文纯文本（检索与 embedding 使用）</td></tr>
                    <tr><td>contentFormatted</td><td>Body</td><td>否</td><td>富文本 HTML 或 Markdown</td></tr>
                    <tr><td>tags</td><td>Body</td><td>否</td><td>关键词数组，如 <code>["政策","报销"]</code></td></tr>
                    <tr><td>attachments</td><td>Body</td><td>否</td><td>附件路径，多个用分号 <code>;</code> 分隔</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ textUpdateExample }}</pre>
                <pre class="spd-code spd-code-light">{{ textUpdateResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>id <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textUpdate.id" size="small" placeholder="TEXT 录入返回的文档 ID" />
                    </div>
                    <div class="spd-test-field">
                      <label>title <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.textUpdate.title" size="small" placeholder="更新后标题，不填则不修改" />
                    </div>
                    <div class="spd-test-field">
                      <label>tags <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.textUpdate.tags" size="small" placeholder="关键词，逗号分隔，如：政策,报销" />
                    </div>
                    <div class="spd-test-field">
                      <label>contentPlain <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.textUpdate.contentPlain" type="textarea" :rows="3" size="small" placeholder="更新后正文" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.textUpdate.loading" :disabled="!testToken || !apiTest.textUpdate.id" @click="testTextUpdate">提交 TEXT 更新</el-button>
                  </div>
                  <div v-if="apiTest.textUpdate.result" class="spd-test-result" :class="testResultClass(apiTest.textUpdate.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.textUpdate.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.textUpdate.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-text-delete" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.5</span>
                    <h4 class="spd-endpoint-name">TEXT 删除</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-delete">DELETE</span>
                    <code class="spd-endpoint-url">{{ textDeleteFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(textDeleteFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">
                    删除已有的 TEXT 文档（软删），并同步移除 ES 索引，<code>id</code> 取自「TEXT 录入」返回的 <code>data</code> 数组。
                    待审账号对已启用/已禁用文档的删除需走审核；其他状态直接删除。
                  </p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>id</td><td>Path</td><td>是</td><td>文档 ID（TEXT 录入返回）</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ textDeleteExample }}</pre>
                <pre class="spd-code spd-code-light">{{ textDeleteResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>id <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textDelete.id" size="small" placeholder="TEXT 录入返回的文档 ID" />
                    </div>
                    <el-button type="danger" size="small" :loading="apiTest.textDelete.loading" :disabled="!testToken || !apiTest.textDelete.id" @click="testTextDelete">删除文档</el-button>
                  </div>
                  <div v-if="apiTest.textDelete.result" class="spd-test-result" :class="testResultClass(apiTest.textDelete.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.textDelete.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.textDelete.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-text-status" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.6</span>
                    <h4 class="spd-endpoint-name">TEXT 状态查询</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-get">GET</span>
                    <code class="spd-endpoint-url">{{ textStatusFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(textStatusFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">
                    按文档 <code>id</code> 查询该 TEXT 文档的状态与处理结果，<code>id</code> 取自「TEXT 录入」返回的 <code>data</code> 数组。
                    TEXT 录入为异步解析，可用本接口轮询 <code>status</code> 直到 <code>enabled</code>（免审）或 <code>pending</code>（待审）。
                  </p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>id</td><td>Path</td><td>是</td><td>文档 ID（TEXT 录入返回）</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ textStatusExample }}</pre>
                <pre class="spd-code spd-code-light">{{ textStatusResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>id <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.textStatus.id" size="small" placeholder="TEXT 录入返回的文档 ID" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.textStatus.loading" :disabled="!testToken || !apiTest.textStatus.id" @click="testTextStatus">查询状态</el-button>
                  </div>
                  <div v-if="apiTest.textStatus.result" class="spd-test-result" :class="testResultClass(apiTest.textStatus.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.textStatus.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.textStatus.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-send" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.7</span>
                    <h4 class="spd-endpoint-name">非流式问答</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ sendFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(sendFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">携带 Token 调用，用户身份与平台账号关联；<code>sessionId</code> 可省略（首次自动创建），多轮对话回传上次返回值。</p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>uniqueKey</td><td>Body</td><td>是</td><td>智能体唯一标识</td></tr>
                    <tr><td>message</td><td>Body</td><td>是</td><td>用户问题</td></tr>
                    <tr><td>sessionId</td><td>Body</td><td>否</td><td>多轮对话回传</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ authSendExample }}</pre>
                <pre class="spd-code spd-code-light">{{ sendResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                    <span v-else class="spd-token-chip">Token 已就绪</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>message <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.authSend.message" type="textarea" :rows="3" size="small" placeholder="请输入问题" />
                    </div>
                    <div class="spd-test-field">
                      <label>sessionId <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.authSend.sessionId" size="small" placeholder="多轮对话时填写" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.authSend.loading" :disabled="!testToken" @click="testAuthSend">发送请求</el-button>
                  </div>
                  <div v-if="apiTest.authSend.result" class="spd-test-result" :class="testResultClass(apiTest.authSend.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.authSend.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.authSend.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-auth-feedback" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.1.8</span>
                    <h4 class="spd-endpoint-name">提交反馈</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ feedbackFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(feedbackFullUrl)">复制地址</el-button>
                  </div>
                  <p class="spd-endpoint-desc">对已登录用户提交的问答反馈（满意/不满意、试运营打分等），<code>messageId</code> 取自问答接口返回的 assistant 消息 ID。</p>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>Authorization</td><td>Header</td><td>是</td><td>Bearer {token}</td></tr>
                    <tr><td>messageId</td><td>Body</td><td>是</td><td>AI 回复消息 ID</td></tr>
                    <tr><td>type</td><td>Body</td><td>是</td><td><code>like</code> 或 <code>dislike</code></td></tr>
                    <tr><td>content</td><td>Body</td><td>否</td><td>补充说明</td></tr>
                    <tr><td>score</td><td>Body</td><td>否</td><td>试运营打分 1-10</td></tr>
                    <tr><td>reasonTags</td><td>Body</td><td>否</td><td>原因标签数组</td></tr>
                    <tr><td>versionOrder</td><td>Body</td><td>否</td><td>回答版本序号</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ authFeedbackExample }}</pre>
                <pre class="spd-code spd-code-light">{{ feedbackResponseExample }}</pre>
                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1.1 登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>messageId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.authFeedback.messageId" size="small" placeholder="问答返回的 messageId" />
                    </div>
                    <div class="spd-test-field">
                      <label>type <span class="spd-required">*</span></label>
                      <el-select v-model="apiTest.authFeedback.type" size="small" style="width: 100%">
                        <el-option label="like（默认 10 分）" value="like" />
                        <el-option label="dislike（默认 5 分）" value="dislike" />
                      </el-select>
                    </div>
                    <div class="spd-test-field">
                      <label>content <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.authFeedback.content" size="small" placeholder="补充说明" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.authFeedback.loading" :disabled="!testToken || !apiTest.authFeedback.messageId" @click="testAuthFeedback">提交反馈</el-button>
                  </div>
                  <div v-if="apiTest.authFeedback.result" class="spd-test-result" :class="testResultClass(apiTest.authFeedback.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.authFeedback.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.authFeedback.result) }}</pre>
                  </div>
                </div>
              </div>
            </div>

            <!-- 3.2 免登接入 -->
            <div id="api-anon" class="spd-api-group">
              <div class="spd-api-group-head">
                <h3 class="spd-api-group-title">3.2 免登接入</h3>
                <span class="spd-endpoint-badge spd-endpoint-badge-open">无需 Token</span>
              </div>
              <p class="spd-api-group-desc">适用于 CRM 等外部系统对接，<strong>无需登录 Token</strong>。通过 <code>uniqueKey</code> + <code>ticketNo</code> / <code>username</code> 关联工单会话。智能体须处于已发布状态。</p>

              <div id="api-anon-send" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.2.1</span>
                    <h4 class="spd-endpoint-name">非流式问答</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-open">无需登录</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ sendFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(sendFullUrl)">复制地址</el-button>
                  </div>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>uniqueKey</td><td>Body</td><td>是</td><td>智能体唯一标识</td></tr>
                    <tr><td>message</td><td>Body</td><td>是</td><td>用户问题</td></tr>
                    <tr><td>sessionId</td><td>Body</td><td>否</td><td>多轮对话回传</td></tr>
                    <tr><td>username</td><td>Body</td><td>否</td><td>CRM 用户名</td></tr>
                    <tr><td>ticketNo</td><td>Body</td><td>否</td><td>CRM 工单编号</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ sendExample }}</pre>
                <pre class="spd-code spd-code-light">{{ sendResponseExample }}</pre>

                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                    <span class="spd-token-chip">无需登录</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>message <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.send.message" type="textarea" :rows="3" size="small" placeholder="请输入问题" />
                    </div>
                    <div class="spd-test-field">
                      <label>sessionId <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.send.sessionId" size="small" placeholder="多轮对话时填写" />
                    </div>
                    <div class="spd-test-field">
                      <label>username <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.send.username" size="small" placeholder="CRM 用户名" />
                    </div>
                    <div class="spd-test-field">
                      <label>ticketNo <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.send.ticketNo" size="small" placeholder="CRM 工单编号" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.send.loading" @click="testSend">发送请求</el-button>
                  </div>
                  <div v-if="apiTest.send.result" class="spd-test-result" :class="testResultClass(apiTest.send.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.send.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.send.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-anon-feedback" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.2.2</span>
                    <h4 class="spd-endpoint-name">提交反馈</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-open">无需登录</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-post">POST</span>
                    <code class="spd-endpoint-url">{{ feedbackFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(feedbackFullUrl)">复制地址</el-button>
                  </div>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>messageId</td><td>Body</td><td>是</td><td>AI 回复消息 ID，取自问答接口返回的 <code>data.messageId</code>（assistant 消息）</td></tr>
                    <tr><td>type</td><td>Body</td><td>是</td><td>反馈类型：<code>like</code>（满意）或 <code>dislike</code>（不满意）</td></tr>
                    <tr><td>content</td><td>Body</td><td>否</td><td>补充说明文字，如点踩原因描述</td></tr>
                    <tr><td>score</td><td>Body</td><td>否</td><td>试运营打分，1-10 分；未传时 <code>like</code> 默认 10 分，<code>dislike</code> 默认 5 分</td></tr>
                    <tr><td>reasonTags</td><td>Body</td><td>否</td><td>原因标签数组，如 <code>["答非所问","内容不准确"]</code></td></tr>
                    <tr><td>versionOrder</td><td>Body</td><td>否</td><td>回答版本序号；不传或 0 表示当前版本，1/2/3… 表示历史重生成版本</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ feedbackExample }}</pre>
                <pre class="spd-code spd-code-light">{{ feedbackResponseExample }}</pre>

                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>messageId <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.feedback.messageId" size="small" placeholder="问答返回的 messageId" />
                    </div>
                    <div class="spd-test-field">
                      <label>type <span class="spd-required">*</span></label>
                      <el-select v-model="apiTest.feedback.type" size="small" style="width: 100%">
                        <el-option label="like（默认 10 分）" value="like" />
                        <el-option label="dislike（默认 5 分）" value="dislike" />
                      </el-select>
                    </div>
                    <div class="spd-test-field">
                      <label>content <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.feedback.content" size="small" placeholder="补充说明" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.feedback.loading" :disabled="!apiTest.feedback.messageId" @click="testFeedback">提交反馈</el-button>
                  </div>
                  <div v-if="apiTest.feedback.result" class="spd-test-result" :class="testResultClass(apiTest.feedback.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.feedback.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.feedback.result) }}</pre>
                  </div>
                </div>
              </div>

              <div id="api-anon-crm" class="spd-endpoint">
                <div class="spd-endpoint-head">
                  <div class="spd-endpoint-title-row">
                    <span class="spd-endpoint-index">3.2.3</span>
                    <h4 class="spd-endpoint-name">CRM 工单反查</h4>
                    <span class="spd-endpoint-badge spd-endpoint-badge-open">无需登录</span>
                  </div>
                  <div class="spd-endpoint-url-row">
                    <span class="spd-method spd-method-get">GET</span>
                    <code class="spd-endpoint-url">{{ crmVisitFullUrl }}</code>
                    <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(crmVisitFullUrl)">复制地址</el-button>
                  </div>
                </div>
                <table class="spd-param-table">
                  <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                  <tbody>
                    <tr><td>uniqueKey</td><td>Query</td><td>是</td><td>智能体唯一标识</td></tr>
                    <tr><td>ticketNo</td><td>Query</td><td>是</td><td>CRM 工单编号</td></tr>
                    <tr><td>username</td><td>Query</td><td>否</td><td>CRM 用户名，用于辅助定位会话</td></tr>
                  </tbody>
                </table>
                <pre class="spd-code">{{ crmVisitExample }}</pre>
                <pre class="spd-code spd-code-light">{{ crmVisitResponseExample }}</pre>

                <div class="spd-endpoint-test">
                  <div class="spd-endpoint-test-head">
                    <span class="spd-endpoint-test-icon">▶</span>
                    <span>在线测试</span>
                  </div>
                  <div class="spd-test-form spd-test-form-col">
                    <div class="spd-test-field">
                      <label>ticketNo <span class="spd-required">*</span></label>
                      <el-input v-model="apiTest.crm.ticketNo" size="small" placeholder="工单编号" />
                    </div>
                    <div class="spd-test-field">
                      <label>username <span class="spd-optional-text">可选</span></label>
                      <el-input v-model="apiTest.crm.username" size="small" placeholder="CRM 用户名" />
                    </div>
                    <el-button type="primary" size="small" :loading="apiTest.crm.loading" :disabled="!apiTest.crm.ticketNo" @click="testCrmVisit">查询</el-button>
                  </div>
                  <div v-if="apiTest.crm.result" class="spd-test-result" :class="testResultClass(apiTest.crm.result)">
                    <p class="spd-test-result-title">{{ testResultLabel(apiTest.crm.result) }}</p>
                    <pre class="spd-code spd-code-result">{{ formatJson(apiTest.crm.result) }}</pre>
                  </div>
                </div>
              </div>
            </div>
          </section>
        </main>
      </div>
    </template>
  </div>
</template>

<script>
import { getPublicAgentPublishDetail, publicChatApi } from '@/api/knowledgeBaseManagement'
import request from '@/utils/request'

export default {
  name: 'AgentPublishDetail',
  data() {
    return {
      loading: false,
      notFound: false,
      detail: null,
      testToken: '',
      apiTest: {
        login: { username: '', password: '', loading: false, result: null },
        kbSupplement: { sessionId: '', messageId: '', knowledgeId: '', title: '', contentPlain: '', loading: false, result: null },
        textDoc: { knowledgeId: '', title: '', tags: '', contentPlain: '', contentFormatted: '', loading: false, result: null },
        textUpdate: { id: '', title: '', tags: '', contentPlain: '', contentFormatted: '', loading: false, result: null },
        textDelete: { id: '', loading: false, result: null },
        textStatus: { id: '', loading: false, result: null },
        authSend: { message: '', sessionId: '', loading: false, result: null },
        authFeedback: { messageId: '', type: 'like', content: '', loading: false, result: null },
        send: { message: '', sessionId: '', username: '', ticketNo: '', loading: false, result: null },
        feedback: { messageId: '', type: 'like', content: '', loading: false, result: null },
        crm: { ticketNo: '', username: '', loading: false, result: null }
      }
    }
  },
  computed: {
    uniqueKey() {
      return this.$route.params.uniqueKey || ''
    },
    apiPrefix() {
      const base = (process.env.VUE_APP_BASE_API || '').replace(/\/+$/, '')
      const origin = window.location.origin
      return `${origin}${base}`
    },
    pageFullUrl() {
      if (!this.detail || !this.detail.pagePath) return ''
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      const path = String(this.detail.pagePath).replace(/^\//, '')
      return `${window.location.origin}${prefix}${path}`
    },
    heroDesc() {
      if (!this.detail || !this.detail.description) return ''
      const desc = String(this.detail.description).trim()
      const title = String(this.detail.name || '').trim()
      if (!desc || desc === title) return ''
      return desc
    },
    heroMetaItems() {
      if (!this.detail) return []
      const items = []
      if (this.detail.publishedAt) {
        items.push({ key: 'time', label: `更新时间 ${this.formatTime(this.detail.publishedAt)}` })
      }
      if (this.detail.uniqueKey) {
        items.push({ key: 'key', label: this.detail.uniqueKey })
      }
      return items
    },
    sendFullUrl() {
      return `${this.apiPrefix}${this.detail && this.detail.chatSendPath ? this.detail.chatSendPath : '/public/chat/send'}`
    },
    loginPath() {
      return (this.detail && this.detail.loginPath) || '/ai/getToken'
    },
    kbSupplementPath() {
      return (this.detail && this.detail.kbSupplementPath) || '/public/chat/kb-supplement'
    },
    textDocPath() {
      return (this.detail && this.detail.documentsPath) || '/know/documents'
    },
    loginFullUrl() {
      return `${this.apiPrefix}${this.loginPath}`
    },
    kbSupplementFullUrl() {
      return `${this.apiPrefix}${this.kbSupplementPath}`
    },
    textDocFullUrl() {
      return `${this.apiPrefix}${this.textDocPath}`
    },
    textUpdateFullUrl() {
      return `${this.apiPrefix}${this.textDocPath}/{id}`
    },
    textDeleteFullUrl() {
      return `${this.apiPrefix}${this.textDocPath}/{id}`
    },
    textStatusFullUrl() {
      return `${this.apiPrefix}${this.textDocPath}/{id}/status`
    },
    feedbackFullUrl() {
      return `${this.apiPrefix}${this.detail && this.detail.feedbackPath ? this.detail.feedbackPath : '/public/chat/feedback'}`
    },
    crmVisitFullUrl() {
      const path = (this.detail && this.detail.crmVisitPath) || '/public/chat/crm/visit'
      return `${this.apiPrefix}${path}?uniqueKey=${encodeURIComponent(this.uniqueKey)}&ticketNo={工单编号}`
    },
    crmVisitExample() {
      return `GET ${this.apiPrefix}${(this.detail && this.detail.crmVisitPath) || '/public/chat/crm/visit'}?uniqueKey=${this.uniqueKey}&ticketNo=WO20260714001&username=zhangsan`
    },
    crmVisitResponseExample() {
      return `{
  "code": 200,
  "data": {
    "sessionId": 123,
    "userKey": "工单WO20260714001",
    "source": "ticket",
    "messages": [
      { "id": 45677, "role": "user", "content": "用户问题" },
      { "id": 45678, "role": "assistant", "content": "AI 回答" }
    ]
  }
}`
    },
    sendExample() {
      return `POST ${this.sendFullUrl}
Content-Type: application/json

{
  "uniqueKey": "${this.uniqueKey}",
  "message": "用户问题",
  "ticketNo": "WO20260714001",
  "username": "zhangsan"
}`
    },
    authSendExample() {
      return `POST ${this.sendFullUrl}
Content-Type: application/json
Authorization: Bearer {token}

{
  "uniqueKey": "${this.uniqueKey}",
  "message": "用户问题",
  "sessionId": 123
}`
    },
    loginExample() {
      return `POST ${this.loginFullUrl}
Content-Type: application/json

{
  "username": "your_username",
  "password": "your_password"
}

// 响应 token 字段即为 access_token，后续接口放入 Header：
// Authorization: Bearer {token}`
    },
    loginResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功",
  "token": "eyJhbGciOiJIUzUxMiJ9..."
}`
    },
    kbSupplementExample() {
      const agentId = (this.detail && this.detail.agentId) || '{agentId}'
      return `POST ${this.kbSupplementFullUrl}
Content-Type: application/json
Authorization: Bearer {token}

{
  "agentId": ${agentId},
  "sessionId": 123,
  "messageId": 45678,
  "knowledgeId": 1,
  "title": "补充知识标题",
  "docType": "text",
  "contentPlain": "补充录入的正文内容",
  "questionText": "关联的用户问题"
}`
    },
    kbSupplementResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "id": 1001,
    "documentId": 2001,
    "auditStatus": "pending"
  }
}`
    },
    textDocExample() {
      return `POST ${this.textDocFullUrl}
Content-Type: application/json
Authorization: Bearer {token}

[
  {
    "knowledgeId": 1,
    "title": "知识库 TEXT 文档标题",
    "docType": "text",
    "contentPlain": "正文纯文本内容，用于检索与向量化。",
    "tags": ["政策", "报销"]
  }
]`
    },
    textDocResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功",
  "data": [1001, 1002]
}

// 说明：接口异步处理文档。data 为本次成功登记的文档 id 数组，与请求数组一一对应，
// 可用于后续「TEXT 更新 / TEXT 删除」；
// contentFormatted 可不传，后端会用 contentPlain 赋值后再入库；
// 需审核账号 → 文档进入 pending；免审账号 → 处理完成后 enabled。`
    },
    textUpdateExample() {
      return `PUT ${this.textUpdateFullUrl}
Content-Type: application/json
Authorization: Bearer {token}

{
  "title": "更新后的文档标题",
  "contentPlain": "更新后的正文纯文本，用于检索与向量化。",
  "tags": ["政策", "报销"]
}`
    },
    textUpdateResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功"
}

// 说明：仅更新标题/正文/标签/附件；正文变更会同步到 ES 检索。
// 待审账号：编辑走审核，审核通过后才生效（文档进入 pending）。`
    },
    textDeleteExample() {
      return `DELETE ${this.textDeleteFullUrl}
Authorization: Bearer {token}

（无请求体）`
    },
    textDeleteResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功"
}

// 说明：删除 TEXT 文档（软删），并同步移除 ES 索引。
// 待审账号：已启用/已禁用文档的删除需走审核；其他状态直接删除。`
    },
    textStatusExample() {
      return `GET ${this.textStatusFullUrl}
Authorization: Bearer {token}

（无请求体）`
    },
    textStatusResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功",
  "data": {
    "id": 1001,
    "knowledgeId": 1,
    "title": "知识库 TEXT 文档标题",
    "docType": "text",
    "status": "enabled",
    "processError": null,
    "needAudit": false
  }
}

// 说明：按文档 id 查询状态与处理结果，供异步创建后轮询。
// status 取值：processing 处理中 / enabled 已启用 / pending 待审核 / failed 处理失败 /
//              rejected 已驳回 / withdrawn 已撤回 / disabled 已禁用。
// processError 处理失败时为失败原因；needAudit=true 表示该账号走审核。`
    },
    authFeedbackExample() {
      return `POST ${this.feedbackFullUrl}
Content-Type: application/json
Authorization: Bearer {token}

{
  "messageId": 45678,
  "type": "dislike",
  "content": "回答不准确",
  "reasonTags": ["答非所问"],
  "versionOrder": 0
}`
    },
    sendResponseExample() {
      return `{
  "code": 200,
  "data": {
    "sessionId": 123,
    "messageId": 45678,
    "userMessageId": 45677,
    "reply": "AI 回答内容"
  }
}`
    },
    feedbackExample() {
      return `POST ${this.feedbackFullUrl}
Content-Type: application/json

{
  "messageId": 45678,
  "type": "dislike",
  "content": "回答不准确",
  "reasonTags": ["答非所问"],
  "versionOrder": 0
}

// score 可选；未传时 like 默认 10 分，dislike 默认 5 分`
    },
    feedbackResponseExample() {
      return `{
  "code": 200,
  "msg": "操作成功"
}`
    }
  },
  created() {
    this.loadDetail()
  },
  methods: {
    loadDetail() {
      if (!this.uniqueKey) {
        this.notFound = true
        return
      }
      this.loading = true
      getPublicAgentPublishDetail(this.uniqueKey)
        .then(res => {
          if (res && res.code === 200 && res.data) {
            this.detail = res.data
            this.notFound = false
          } else {
            this.notFound = true
          }
        })
        .catch(() => {
          this.notFound = true
        })
        .finally(() => {
          this.loading = false
        })
    },
    formatTime(val) {
      if (!val) return ''
      const d = new Date(val)
      if (isNaN(d.getTime())) return String(val)
      return d.toLocaleString()
    },
    copyText(text) {
      if (!text) return
      const ta = document.createElement('textarea')
      ta.value = text
      document.body.appendChild(ta)
      ta.select()
      try {
        document.execCommand('copy')
        this.$message.success('已复制')
      } catch (e) {
        this.$message.error('复制失败')
      }
      document.body.removeChild(ta)
    },
    openPage() {
      if (this.pageFullUrl) window.open(this.pageFullUrl, '_blank')
    },
    formatJson(obj) {
      if (obj == null) return ''
      try {
        return JSON.stringify(obj, null, 2)
      } catch (e) {
        return String(obj)
      }
    },
    testResultClass(result) {
      if (!result) return ''
      const code = result.code
      if (code === 200 || code === '200') return 'spd-test-result-ok'
      return 'spd-test-result-err'
    },
    testResultLabel(result) {
      if (!result) return '返回结果'
      const code = result.code
      if (code === 200 || code === '200') return '✓ 请求成功'
      return '✗ 请求失败'
    },
    formatTestError(e) {
      if (e && e.response && e.response.data) return e.response.data
      return { code: 'error', msg: (e && e.message) || '请求失败' }
    },
    applySendResultToTests(data, ticketNo) {
      if (!data) return
      if (data.sessionId != null) {
        const sid = String(data.sessionId)
        this.apiTest.send.sessionId = sid
        this.apiTest.authSend.sessionId = sid
        this.apiTest.kbSupplement.sessionId = sid
        this.apiTest.crm.ticketNo = ticketNo || this.apiTest.crm.ticketNo
      }
      if (data.messageId != null) {
        const mid = String(data.messageId)
        this.apiTest.feedback.messageId = mid
        this.apiTest.authFeedback.messageId = mid
        this.apiTest.kbSupplement.messageId = mid
      }
    },
    async testLogin() {
      const { username, password } = this.apiTest.login
      if (!username || !password) {
        this.$message.warning('请填写用户名和密码')
        return
      }
      this.apiTest.login.loading = true
      this.apiTest.login.result = null
      try {
        const res = await request({
          url: this.loginPath,
          method: 'post',
          headers: { isToken: false, repeatSubmit: false },
          data: { username, password }
        })
        this.apiTest.login.result = res
        const token = res && res.token
        if (token) {
          this.testToken = token
          this.$message.success('登录成功，Token 已保存')
        }
      } catch (e) {
        this.apiTest.login.result = this.formatTestError(e)
      } finally {
        this.apiTest.login.loading = false
      }
    },
    async testAuthSend() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const message = (this.apiTest.authSend.message || '').trim()
      if (!message) {
        this.$message.warning('请填写提问内容')
        return
      }
      const body = { uniqueKey: this.uniqueKey, message }
      const sid = (this.apiTest.authSend.sessionId || '').trim()
      if (sid) {
        const n = Number(sid)
        if (!Number.isNaN(n)) body.sessionId = n
      }
      this.apiTest.authSend.loading = true
      this.apiTest.authSend.result = null
      try {
        const res = await request({
          url: (this.detail && this.detail.chatSendPath) || '/public/chat/send',
          method: 'post',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: body,
          timeout: 1800000
        })
        this.apiTest.authSend.result = res
        this.applySendResultToTests(res && res.data)
      } catch (e) {
        this.apiTest.authSend.result = this.formatTestError(e)
      } finally {
        this.apiTest.authSend.loading = false
      }
    },
    async testAuthFeedback() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const messageId = (this.apiTest.authFeedback.messageId || '').trim()
      if (!messageId) {
        this.$message.warning('请填写 messageId')
        return
      }
      const type = this.apiTest.authFeedback.type || 'like'
      const content = (this.apiTest.authFeedback.content || '').trim()
      this.apiTest.authFeedback.loading = true
      this.apiTest.authFeedback.result = null
      try {
        const res = await request({
          url: (this.detail && this.detail.feedbackPath) || '/public/chat/feedback',
          method: 'post',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: { messageId: Number(messageId), type, content }
        })
        this.apiTest.authFeedback.result = res
      } catch (e) {
        this.apiTest.authFeedback.result = this.formatTestError(e)
      } finally {
        this.apiTest.authFeedback.loading = false
      }
    },
    async testKbSupplement() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const agentId = this.detail && this.detail.agentId
      if (!agentId) {
        this.$message.warning('智能体信息未加载')
        return
      }
      const sessionId = (this.apiTest.kbSupplement.sessionId || '').trim()
      const messageId = (this.apiTest.kbSupplement.messageId || '').trim()
      const knowledgeId = (this.apiTest.kbSupplement.knowledgeId || '').trim()
      const title = (this.apiTest.kbSupplement.title || '').trim()
      const contentPlain = (this.apiTest.kbSupplement.contentPlain || '').trim()
      if (!sessionId || !messageId || !knowledgeId || !title || !contentPlain) {
        this.$message.warning('请填写必填项')
        return
      }
      this.apiTest.kbSupplement.loading = true
      this.apiTest.kbSupplement.result = null
      try {
        const res = await request({
          url: this.kbSupplementPath,
          method: 'post',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: {
            agentId,
            sessionId: Number(sessionId),
            messageId: Number(messageId),
            knowledgeId: Number(knowledgeId),
            title,
            docType: 'text',
            contentPlain
          }
        })
        this.apiTest.kbSupplement.result = res
      } catch (e) {
        this.apiTest.kbSupplement.result = this.formatTestError(e)
      } finally {
        this.apiTest.kbSupplement.loading = false
      }
    },
    async testTextDoc() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const knowledgeId = (this.apiTest.textDoc.knowledgeId || '').trim()
      const title = (this.apiTest.textDoc.title || '').trim()
      const contentPlain = (this.apiTest.textDoc.contentPlain || '').trim()
      if (!knowledgeId || !title || !contentPlain) {
        this.$message.warning('请填写 knowledgeId、title、contentPlain')
        return
      }
      if (title.length > 100) {
        this.$message.warning('文档标题不能超过 100 个字符')
        return
      }
      const tags = (this.apiTest.textDoc.tags || '')
        .split(/[,，]/)
        .map(t => t.trim())
        .filter(Boolean)
      let contentFormatted = (this.apiTest.textDoc.contentFormatted || '').trim()
      const doc = {
        knowledgeId: Number(knowledgeId),
        title,
        docType: 'text',
        contentPlain
      }
      if (contentFormatted) {
        doc.contentFormatted = contentFormatted
      }
      if (tags.length) doc.tags = tags

      this.apiTest.textDoc.loading = true
      this.apiTest.textDoc.result = null
      try {
        const res = await request({
          url: this.textDocPath,
          method: 'post',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: [doc]
        })
        this.apiTest.textDoc.result = res
      } catch (e) {
        this.apiTest.textDoc.result = this.formatTestError(e)
      } finally {
        this.apiTest.textDoc.loading = false
      }
    },
    async testTextUpdate() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const id = (this.apiTest.textUpdate.id || '').trim()
      if (!id) {
        this.$message.warning('请填写 id')
        return
      }
      const title = (this.apiTest.textUpdate.title || '').trim()
      const contentPlain = (this.apiTest.textUpdate.contentPlain || '').trim()
      if (!title && !contentPlain) {
        this.$message.warning('请至少填写 title 或 contentPlain')
        return
      }
      if (title.length > 100) {
        this.$message.warning('文档标题不能超过 100 个字符')
        return
      }
      const tags = (this.apiTest.textUpdate.tags || '')
        .split(/[,，]/)
        .map(t => t.trim())
        .filter(Boolean)
      const body = {}
      if (title) body.title = title
      if (tags.length) body.tags = tags
      if (contentPlain) body.contentPlain = contentPlain

      this.apiTest.textUpdate.loading = true
      this.apiTest.textUpdate.result = null
      try {
        const res = await request({
          url: `${this.textDocPath}/${id}`,
          method: 'put',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: body
        })
        this.apiTest.textUpdate.result = res
      } catch (e) {
        this.apiTest.textUpdate.result = this.formatTestError(e)
      } finally {
        this.apiTest.textUpdate.loading = false
      }
    },
    async testTextDelete() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const id = (this.apiTest.textDelete.id || '').trim()
      if (!id) {
        this.$message.warning('请填写 id')
        return
      }
      this.apiTest.textDelete.loading = true
      this.apiTest.textDelete.result = null
      try {
        const res = await request({
          url: `${this.textDocPath}/${id}`,
          method: 'delete',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          }
        })
        this.apiTest.textDelete.result = res
      } catch (e) {
        this.apiTest.textDelete.result = this.formatTestError(e)
      } finally {
        this.apiTest.textDelete.loading = false
      }
    },
    async testTextStatus() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1.1 登录')
        return
      }
      const id = (this.apiTest.textStatus.id || '').trim()
      if (!id) {
        this.$message.warning('请填写 id')
        return
      }
      this.apiTest.textStatus.loading = true
      this.apiTest.textStatus.result = null
      try {
        const res = await request({
          url: `${this.textDocPath}/${id}/status`,
          method: 'get',
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          }
        })
        this.apiTest.textStatus.result = res
      } catch (e) {
        this.apiTest.textStatus.result = this.formatTestError(e)
      } finally {
        this.apiTest.textStatus.loading = false
      }
    },
    async testSend() {
      const message = (this.apiTest.send.message || '').trim()
      if (!message) {
        this.$message.warning('请填写提问内容')
        return
      }
      const body = { uniqueKey: this.uniqueKey, message }
      const sid = (this.apiTest.send.sessionId || '').trim()
      if (sid) {
        const n = Number(sid)
        if (!Number.isNaN(n)) body.sessionId = n
      }
      const username = (this.apiTest.send.username || '').trim()
      if (username) body.username = username
      const ticketNo = (this.apiTest.send.ticketNo || '').trim()
      if (ticketNo) body.ticketNo = ticketNo

      this.apiTest.send.loading = true
      this.apiTest.send.result = null
      try {
        const res = await publicChatApi.sendMessage(body)
        this.apiTest.send.result = res
        this.applySendResultToTests(res && res.data, ticketNo)
      } catch (e) {
        this.apiTest.send.result = this.formatTestError(e)
      } finally {
        this.apiTest.send.loading = false
      }
    },
    async testFeedback() {
      const messageId = (this.apiTest.feedback.messageId || '').trim()
      if (!messageId) {
        this.$message.warning('请填写 messageId')
        return
      }
      const type = this.apiTest.feedback.type || 'like'
      const content = (this.apiTest.feedback.content || '').trim()
      this.apiTest.feedback.loading = true
      this.apiTest.feedback.result = null
      try {
        const res = await publicChatApi.submitFeedback(Number(messageId), type, content)
        this.apiTest.feedback.result = res
      } catch (e) {
        this.apiTest.feedback.result = this.formatTestError(e)
      } finally {
        this.apiTest.feedback.loading = false
      }
    },
    async testCrmVisit() {
      const ticketNo = (this.apiTest.crm.ticketNo || '').trim()
      if (!ticketNo) {
        this.$message.warning('请填写工单编号')
        return
      }
      const params = { uniqueKey: this.uniqueKey, ticketNo }
      const username = (this.apiTest.crm.username || '').trim()
      if (username) params.username = username

      this.apiTest.crm.loading = true
      this.apiTest.crm.result = null
      try {
        const res = await publicChatApi.crmVisit(params)
        this.apiTest.crm.result = res
        const data = res && res.data
        if (data) {
          if (data.sessionId != null) {
            const sid = String(data.sessionId)
            this.apiTest.send.sessionId = sid
            this.apiTest.authSend.sessionId = sid
            this.apiTest.kbSupplement.sessionId = sid
          }
          const messages = data.messages || []
          const lastAssistant = [...messages].reverse().find(m => m && m.role === 'assistant')
          if (lastAssistant && lastAssistant.id != null) {
            const mid = String(lastAssistant.id)
            this.apiTest.feedback.messageId = mid
            this.apiTest.authFeedback.messageId = mid
            this.apiTest.kbSupplement.messageId = mid
          }
        }
      } catch (e) {
        this.apiTest.crm.result = this.formatTestError(e)
      } finally {
        this.apiTest.crm.loading = false
      }
    }
  }
}
</script>

<style scoped>
.skill-publish-doc { min-height: 100vh; background: #f5f7fb; color: #1f2937; font-size: 14px; }
.spd-not-found { text-align: center; padding: 120px 24px; }
.spd-hero { background: linear-gradient(135deg, #1e3a5f 0%, #2563eb 100%); color: #fff; padding: 48px 24px; }
.spd-hero-inner { max-width: 1100px; margin: 0 auto; display: flex; gap: 32px; flex-wrap: wrap; }
.spd-hero-main { flex: 1; min-width: 280px; }
.spd-hero-badge { display: inline-block; background: rgba(255,255,255,.15); padding: 4px 12px; border-radius: 20px; font-size: 12px; margin-bottom: 12px; }
.spd-hero-title { font-size: 32px; margin: 0 0 12px; font-weight: 700; }
.spd-hero-desc { opacity: .9; line-height: 1.6; margin: 0; }
.spd-hero-meta-row { margin-top: 16px; font-size: 13px; opacity: .85; }
.spd-hero-meta-dot { display: inline-block; width: 4px; height: 4px; background: #fff; border-radius: 50%; margin: 0 8px; vertical-align: middle; }
.spd-hero-card { background: rgba(255,255,255,.12); border-radius: 12px; padding: 20px 24px; min-width: 200px; }
.spd-hero-card-label { font-size: 12px; opacity: .8; margin: 0 0 4px; }
.spd-hero-card-value { font-size: 20px; font-weight: 700; margin: 0; }
.spd-hero-card-hint { font-size: 12px; opacity: .75; margin: 8px 0 0; }
.spd-layout { max-width: 1100px; margin: 0 auto; padding: 32px 24px 64px; display: flex; gap: 32px; align-items: flex-start; }
.spd-toc { width: 200px; flex-shrink: 0; position: sticky; top: 24px; }
.spd-toc-title { font-weight: 600; margin: 0 0 12px; font-size: 13px; color: #6b7280; }
.spd-toc-link { display: block; color: #374151; text-decoration: none; padding: 6px 0; font-size: 13px; }
.spd-toc-link:hover { color: #2563eb; }
.spd-toc-sub { padding-left: 12px; color: #6b7280; }
.spd-toc-sub2 { padding-left: 24px; font-size: 12px; }
.spd-main { flex: 1; min-width: 0; }
.spd-section { background: #fff; border-radius: 12px; padding: 28px; margin-bottom: 24px; box-shadow: 0 1px 3px rgba(0,0,0,.06); }
.spd-section-head { display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }
.spd-section-num { font-size: 13px; font-weight: 700; color: #2563eb; background: #eff6ff; padding: 4px 10px; border-radius: 6px; }
.spd-section-title { margin: 0; font-size: 20px; }
.spd-lead { color: #4b5563; line-height: 1.7; margin: 0 0 16px; }
.spd-info-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; margin: 0; }
.spd-info-item dt { font-size: 12px; color: #6b7280; margin-bottom: 4px; }
.spd-info-item dd { margin: 0; font-weight: 500; }
.spd-info-full { grid-column: 1 / -1; }
.spd-link-card { background: #f9fafb; border: 1px solid #e5e7eb; border-radius: 8px; padding: 16px; }
.spd-link-label { font-size: 12px; color: #6b7280; margin: 0 0 8px; }
.spd-link-url { display: block; word-break: break-all; font-size: 13px; margin-bottom: 12px; }
.spd-link-actions { display: flex; gap: 8px; }
.spd-endpoint { border-top: 1px solid #f3f4f6; padding-top: 24px; margin-top: 24px; }
.spd-endpoint-title-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.spd-endpoint-index { font-weight: 700; color: #2563eb; }
.spd-endpoint-name { margin: 0; font-size: 16px; }
.spd-endpoint-badge { font-size: 11px; padding: 2px 8px; border-radius: 4px; }
.spd-endpoint-badge-open { background: #ecfdf5; color: #059669; }
.spd-endpoint-badge-auth { background: #fef3c7; color: #b45309; }
.spd-api-group { margin-top: 8px; }
.spd-api-group-head { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 8px; }
.spd-api-group-title { margin: 0; font-size: 18px; font-weight: 600; color: #1f2937; }
.spd-api-group-desc { color: #6b7280; font-size: 13px; line-height: 1.7; margin: 0 0 8px; }
.spd-endpoint-desc { color: #6b7280; font-size: 13px; margin: 0 0 12px; line-height: 1.6; }
.spd-test-input { width: 160px; }
.spd-test-warn-inline { font-size: 11px; font-weight: normal; color: #e6a23c; }
.spd-test-form { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.spd-endpoint-url-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.spd-method { font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 4px; }
.spd-method-post { background: #dbeafe; color: #1d4ed8; }
.spd-method-get { background: #d1fae5; color: #047857; }
.spd-method-put { background: #fef3c7; color: #b45309; }
.spd-method-delete { background: #fee2e2; color: #b91c1c; }
.spd-endpoint-url { font-size: 12px; word-break: break-all; }
.spd-param-table { width: 100%; border-collapse: collapse; font-size: 13px; margin-bottom: 12px; }
.spd-param-table th, .spd-param-table td { border: 1px solid #e5e7eb; padding: 8px 10px; text-align: left; }
.spd-param-table th { background: #f9fafb; }
.spd-code { background: #1e293b; color: #e2e8f0; padding: 14px; border-radius: 8px; font-size: 12px; overflow-x: auto; white-space: pre-wrap; margin: 8px 0; }
.spd-code-light { background: #f8fafc; color: #334155; border: 1px solid #e2e8f0; }
.spd-endpoint-test { padding: 14px 18px 16px; background: #fafbfc; border-radius: 8px; margin-top: 12px; }
.spd-endpoint-test-head { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; font-size: 13px; font-weight: 600; color: #303133; }
.spd-endpoint-test-icon { display: inline-flex; align-items: center; justify-content: center; width: 20px; height: 20px; border-radius: 50%; background: #409eff; color: #fff; font-size: 9px; }
.spd-token-chip { font-size: 11px; font-weight: normal; padding: 2px 8px; border-radius: 10px; background: #f0f9eb; color: #67c23a; }
.spd-required { color: #f56c6c; }
.spd-optional-text { color: #909399; font-weight: normal; }
.spd-test-form-col { flex-direction: column; align-items: stretch; }
.spd-test-field { display: flex; flex-direction: column; gap: 4px; }
.spd-test-field label { font-size: 12px; color: #606266; font-weight: 500; }
.spd-test-result { margin-top: 12px; padding: 10px 12px; background: #fff; border: 1px solid #e4e7ed; border-radius: 6px; }
.spd-test-result-title { margin: 0 0 8px; font-size: 12px; font-weight: 600; color: #303133; }
.spd-test-result-ok { border-left: 3px solid #67c23a; }
.spd-test-result-err { border-left: 3px solid #f56c6c; }
.spd-test-result-ok .spd-test-result-title { color: #67c23a; }
.spd-test-result-err .spd-test-result-title { color: #f56c6c; }
.spd-code-result { margin: 0; max-height: 320px; overflow: auto; font-size: 11px; }
@media (max-width: 768px) {
  .spd-layout { flex-direction: column; }
  .spd-toc { width: 100%; position: static; }
  .spd-info-grid { grid-template-columns: 1fr; }
}
</style>
