<template>
  <div class="skill-publish-doc" v-loading="loading">
    <template v-if="notFound">
      <div class="spd-not-found">
        <h1>404</h1>
        <p>页面不存在或技能已下线</p>
      </div>
    </template>

    <template v-else-if="detail">
      <header class="spd-hero">
        <div class="spd-hero-inner">
          <div class="spd-hero-main">
            <span class="spd-hero-badge">技能接入说明</span>
            <h1 class="spd-hero-title">{{ heroTitle }}</h1>
            <p v-if="heroDesc" class="spd-hero-desc">{{ heroDesc }}</p>
            <div v-if="heroMetaItems.length" class="spd-hero-meta-row">
              <span
                v-for="(item, idx) in heroMetaItems"
                :key="item.key"
                class="spd-hero-meta-item"
              >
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
            <a href="#skill-desc" class="spd-toc-link">1. 技能描述</a>
            <a href="#page-access" class="spd-toc-link">2. 页面接入</a>
            <a href="#page-flow" class="spd-toc-link spd-toc-sub">使用流程</a>
            <a href="#page-link" class="spd-toc-link spd-toc-sub">访问链接</a>
            <a href="#api-access" class="spd-toc-link">3. API 接入</a>
            <a href="#api-flow" class="spd-toc-link spd-toc-sub">调用流程</a>
            <a href="#api-login" class="spd-toc-link spd-toc-sub">3.1 登录鉴权</a>
            <a href="#api-upload" class="spd-toc-link spd-toc-sub">3.2 上传附件</a>
            <a href="#api-send" class="spd-toc-link spd-toc-sub">3.3 提问接口</a>
          </nav>
        </aside>

        <main class="spd-main">
          <!-- 1. 技能描述 -->
          <section id="skill-desc" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">01</span>
              <h2 class="spd-section-title">技能描述</h2>
            </div>
            <p class="spd-lead">
              本节介绍已发布技能的基本信息，帮助接入方了解技能用途与能力边界。
            </p>

            <dl class="spd-info-grid">
              <div class="spd-info-item">
                <dt>技能名称</dt>
                <dd>{{ detail.displayName || detail.skillName || '—' }}</dd>
              </div>
              <div class="spd-info-item">
                <dt>技能标识</dt>
                <dd><code>{{ detail.skillName || '—' }}</code></dd>
              </div>
              <div class="spd-info-item spd-info-full">
                <dt>简介</dt>
                <dd>{{ detail.description || '暂无简介' }}</dd>
              </div>
              <div v-if="tagList.length" class="spd-info-item spd-info-full">
                <dt>标签</dt>
                <dd class="spd-tags">
                  <span v-for="t in tagList" :key="t" class="spd-tag">{{ t }}</span>
                </dd>
              </div>
            </dl>

            <div v-if="detail.skillMdPreview" class="spd-md-preview">
              <p class="spd-block-label">能力说明（SKILL.md）</p>
              <div class="spd-md-scroll">
                <MarkdownPreview
                  :content="skillMdRendered"
                  :llm-layout-fix="false"
                  mermaid-lazy-mode="echo"
                />
              </div>
            </div>
          </section>

          <!-- 2. 页面接入 -->
          <section id="page-access" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">02</span>
              <h2 class="spd-section-title">页面接入</h2>
            </div>
            <p class="spd-lead">
              通过浏览器打开链接即可使用技能，适合人工交互场景。无需编写代码，登录后即可在页面上提问、上传附件并查看回答。
            </p>

            <div class="spd-intro-card spd-intro-page">
              <div class="spd-intro-icon">🖥</div>
              <div class="spd-intro-body">
                <h3>适用场景</h3>
                <p>打开链接 → 登录 → 在网页中对话</p>
                <ul>
                  <li>适合业务人员、试用演示</li>
                  <li>自带会话列表与附件上传 UI</li>
                  <li>无需对接 API</li>
                </ul>
              </div>
            </div>

            <div id="page-flow" class="spd-flow-block">
              <p class="spd-block-label">页面使用流程</p>
              <div class="spd-page-diagram">
                <div class="spd-diagram-step">
                  <div class="spd-diagram-box spd-mock-browser">
                    <div class="spd-mock-bar">
                      <span /><span /><span />
                    </div>
                    <div class="spd-mock-url">{{ pageFullUrl || '访问链接' }}</div>
                  </div>
                  <span class="spd-diagram-label">① 打开链接</span>
                </div>
                <div class="spd-diagram-arrow">→</div>
                <div class="spd-diagram-step">
                  <div class="spd-diagram-box spd-mock-login">
                    <div class="spd-mock-login-title">请登录后使用</div>
                    <div class="spd-mock-field" />
                    <div class="spd-mock-field" />
                    <div class="spd-mock-btn">登录</div>
                  </div>
                  <span class="spd-diagram-label">② 未登录时提示登录</span>
                </div>
                <div class="spd-diagram-arrow">→</div>
                <div class="spd-diagram-step">
                  <div class="spd-diagram-box spd-mock-chat">
                    <div class="spd-mock-chat-bubble spd-mock-user">用户提问…</div>
                    <div class="spd-mock-chat-bubble spd-mock-ai">技能回答…</div>
                  </div>
                  <span class="spd-diagram-label">③ 登录后提问使用</span>
                </div>
              </div>
            </div>

            <div id="page-link" class="spd-link-block">
              <p class="spd-block-label">访问链接</p>
              <p class="spd-hint">链接可直接打开技能使用页；未登录时会跳转登录，登录成功后自动回到该页面。</p>
              <div class="spd-link-row">
                <el-input :value="pageFullUrl" readonly size="small" />
                <el-button size="small" @click="copyText(pageFullUrl)">复制链接</el-button>
                <el-button type="primary" size="small" @click="openPage">打开页面</el-button>
              </div>
            </div>
          </section>

          <!-- 3. API 接入 -->
          <section id="api-access" class="spd-section">
            <div class="spd-section-head">
              <span class="spd-section-num">03</span>
              <h2 class="spd-section-title">API 接入（非流式）</h2>
            </div>
            <p class="spd-lead">
              通过 HTTP 接口将技能能力集成到业务系统。除登录外，提问接口需在 Header 携带
              <code>Authorization: Bearer {token}</code>。<code>sessionId</code> 可不传，系统会自动创建会话并写入用户消息。
            </p>

            <div class="spd-intro-card spd-intro-api">
              <div class="spd-intro-icon">⚙</div>
              <div class="spd-intro-body">
                <h3>适用场景</h3>
                <p>程序调用接口 → 获取 Token → 发送问题</p>
                <ul>
                  <li>适合系统集成、自动化流程</li>
                  <li>非流式，一次请求返回完整回答</li>
                  <li>附件需先上传再传入提问接口</li>
                </ul>
              </div>
            </div>

            <div id="api-flow" class="spd-flow-block">
              <p class="spd-block-label">推荐调用顺序</p>
              <div class="spd-api-flow">
                <div class="spd-api-flow-step">
                  <span class="spd-api-flow-num">1</span>
                  <span>登录获取 Token</span>
                </div>
                <div class="spd-api-flow-line" />
                <div class="spd-api-flow-step spd-api-flow-optional">
                  <span class="spd-api-flow-num">2</span>
                  <span>上传附件（可选）</span>
                </div>
                <div class="spd-api-flow-line" />
                <div class="spd-api-flow-step">
                  <span class="spd-api-flow-num">3</span>
                  <span>提问并获取回答</span>
                </div>
              </div>
              <p class="spd-hint spd-hint-tight">
                需携带文件时，先调用 <code>POST {{ uploadPath }}</code> 上传，将返回的 <code>fileName</code> 填入提问接口的 <code>attachmentUrls</code>。
                多轮对话时，将上次响应中的 <code>sessionId</code> 回传即可继续同一会话。
              </p>
            </div>

            <!-- 3.1 登录鉴权 -->
            <div id="api-login" class="spd-endpoint">
              <div class="spd-endpoint-head">
                <div class="spd-endpoint-title-row">
                  <span class="spd-endpoint-index">3.1</span>
                  <h3 class="spd-endpoint-name">登录鉴权</h3>
                  <span class="spd-endpoint-badge spd-endpoint-badge-open">无需登录</span>
                </div>
                <div class="spd-endpoint-url-row">
                  <span class="spd-method spd-method-post">POST</span>
                  <code class="spd-endpoint-url">{{ apiPrefix }}{{ loginPath }}</code>
                  <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(loginFullUrl)">复制地址</el-button>
                </div>
                <p class="spd-endpoint-desc">使用平台账号获取 Token，仅需用户名与密码，无需验证码。</p>
              </div>

              <div class="spd-endpoint-grid">
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">请求参数</p>
                  <table class="spd-param-table">
                    <thead><tr><th>参数</th><th>类型</th><th>必填</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>username</td><td>string</td><td><span class="spd-required">是</span></td><td>平台用户名</td></tr>
                      <tr><td>password</td><td>string</td><td><span class="spd-required">是</span></td><td>平台密码</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head">
                      <span>请求示例</span>
                      <el-button type="text" size="mini" @click="copyText(loginExample)">复制</el-button>
                    </div>
                    <pre class="spd-code">{{ loginExample }}</pre>
                  </div>
                </div>
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">返回结果</p>
                  <table class="spd-param-table">
                    <thead><tr><th>字段</th><th>类型</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>code</td><td>number</td><td>200 成功，其余失败</td></tr>
                      <tr><td>msg</td><td>string</td><td>提示信息</td></tr>
                      <tr><td>token</td><td>string</td><td>访问令牌，用于后续接口鉴权</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head"><span>响应示例</span></div>
                    <pre class="spd-code spd-code-light">{{ loginResponseExample }}</pre>
                  </div>
                </div>
              </div>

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

            <!-- 3.2 上传附件 -->
            <div id="api-upload" class="spd-endpoint">
              <div class="spd-endpoint-head">
                <div class="spd-endpoint-title-row">
                  <span class="spd-endpoint-index">3.2</span>
                  <h3 class="spd-endpoint-name">上传附件</h3>
                  <span class="spd-endpoint-badge spd-endpoint-badge-optional">可选</span>
                  <span class="spd-endpoint-badge spd-endpoint-badge-open">无需登录</span>
                </div>
                <div class="spd-endpoint-url-row">
                  <span class="spd-method spd-method-post">POST</span>
                  <code class="spd-endpoint-url">{{ apiPrefix }}{{ uploadPath }}</code>
                  <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(uploadFullUrl)">复制地址</el-button>
                </div>
                <p class="spd-endpoint-desc">提问需携带文件时先上传，将返回的 <code>fileName</code> 填入 3.3 提问接口的 <code>attachmentUrls</code>。</p>
              </div>

              <div class="spd-endpoint-grid">
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">请求参数</p>
                  <table class="spd-param-table">
                    <thead><tr><th>参数</th><th>类型</th><th>必填</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>file</td><td>file</td><td><span class="spd-required">是</span></td><td>multipart/form-data 文件字段</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head">
                      <span>请求示例</span>
                      <el-button type="text" size="mini" @click="copyText(uploadExample)">复制</el-button>
                    </div>
                    <pre class="spd-code">{{ uploadExample }}</pre>
                  </div>
                </div>
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">返回结果</p>
                  <table class="spd-param-table">
                    <thead><tr><th>字段</th><th>类型</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>code</td><td>number</td><td>200 成功</td></tr>
                      <tr><td>fileName</td><td>string</td><td>附件路径，填入提问 attachmentUrls</td></tr>
                      <tr><td>url</td><td>string</td><td>完整访问 URL</td></tr>
                      <tr><td>originalFilename</td><td>string</td><td>原始文件名</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head"><span>响应示例</span></div>
                    <pre class="spd-code spd-code-light">{{ uploadResponseExample }}</pre>
                  </div>
                </div>
              </div>

              <div class="spd-endpoint-test">
                <div class="spd-endpoint-test-head">
                  <span class="spd-endpoint-test-icon">▶</span>
                  <span>在线测试</span>
                </div>
                <div class="spd-test-form">
                  <input ref="uploadFileInput" type="file" class="spd-file-input" @change="onTestFileChange" />
                  <el-button size="small" icon="el-icon-upload2" @click="pickTestFile">选择文件</el-button>
                  <span v-if="apiTest.upload.fileName" class="spd-test-file-name">{{ apiTest.upload.fileName }}</span>
                  <el-button type="primary" size="small" :loading="apiTest.upload.loading" :disabled="!apiTest.upload.file" @click="testUpload">发送请求</el-button>
                </div>
                <div v-if="apiTest.upload.result" class="spd-test-result" :class="testResultClass(apiTest.upload.result)">
                  <p class="spd-test-result-title">{{ testResultLabel(apiTest.upload.result) }}</p>
                  <pre class="spd-code spd-code-result">{{ formatJson(apiTest.upload.result) }}</pre>
                </div>
              </div>
            </div>

            <!-- 3.3 提问接口 -->
            <div id="api-send" class="spd-endpoint">
              <div class="spd-endpoint-head">
                <div class="spd-endpoint-title-row">
                  <span class="spd-endpoint-index">3.3</span>
                  <h3 class="spd-endpoint-name">提问接口</h3>
                  <span class="spd-endpoint-badge spd-endpoint-badge-auth">需要 Token</span>
                </div>
                <div class="spd-endpoint-url-row">
                  <span class="spd-method spd-method-post">POST</span>
                  <code class="spd-endpoint-url">{{ sendFullUrl }}</code>
                  <el-button type="text" size="mini" class="spd-copy-btn" @click="copyText(sendFullUrl)">复制地址</el-button>
                </div>
                <p class="spd-endpoint-desc">
                  非流式提问，一次返回完整回答。Header 需带 <code>Authorization: Bearer {token}</code>；
                  <code>sessionId</code> 可省略（系统自动创建），多轮对话回传上次返回的 sessionId。
                </p>
              </div>

              <div class="spd-endpoint-grid">
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">请求参数</p>
                  <table class="spd-param-table">
                    <thead><tr><th>参数</th><th>位置</th><th>必填</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>publishKey</td><td>Query</td><td><span class="spd-required">是</span></td><td>技能发布 Key</td></tr>
                      <tr><td>Authorization</td><td>Header</td><td><span class="spd-required">是</span></td><td>Bearer {token}</td></tr>
                      <tr><td>message</td><td>Body</td><td><span class="spd-required">是</span></td><td>用户问题</td></tr>
                      <tr><td>sessionId</td><td>Body</td><td><span class="spd-optional">否</span></td><td>会话 ID，省略则自动创建</td></tr>
                      <tr><td>attachmentUrls</td><td>Body</td><td><span class="spd-optional">否</span></td><td>附件路径数组</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head">
                      <span>请求示例</span>
                      <el-button type="text" size="mini" @click="copyText(sendExample)">复制</el-button>
                    </div>
                    <pre class="spd-code">{{ sendExample }}</pre>
                  </div>
                </div>
                <div class="spd-endpoint-col">
                  <p class="spd-endpoint-col-title">返回结果</p>
                  <table class="spd-param-table">
                    <thead><tr><th>字段</th><th>类型</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>code</td><td>number</td><td>200 成功</td></tr>
                      <tr><td>data.sessionId</td><td>number</td><td>会话 ID，多轮对话回传</td></tr>
                      <tr><td>data.assistantMessage</td><td>object</td><td>助手回复（id / role / content）</td></tr>
                      <tr><td>data.replyToMessageId</td><td>number</td><td>对应用户消息 ID</td></tr>
                      <tr><td>data.elapsedMs</td><td>number</td><td>生成耗时（ms）</td></tr>
                    </tbody>
                  </table>
                  <div class="spd-code-box">
                    <div class="spd-code-box-head"><span>响应示例</span></div>
                    <pre class="spd-code spd-code-light">{{ responseExample }}</pre>
                  </div>
                </div>
              </div>

              <div class="spd-endpoint-test">
                <div class="spd-endpoint-test-head">
                  <span class="spd-endpoint-test-icon">▶</span>
                  <span>在线测试</span>
                  <span v-if="!testToken" class="spd-test-warn-inline">需先完成 3.1 登录</span>
                  <span v-else class="spd-token-chip">Token 已就绪</span>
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
                    <label>attachmentUrls <span class="spd-optional-text">可选</span></label>
                    <el-input v-model="apiTest.send.attachmentUrlsText" size="small" placeholder="逗号分隔，上传测试成功后会自动填入" />
                  </div>
                  <el-button type="primary" size="small" :loading="apiTest.send.loading" :disabled="!testToken" @click="testSend">发送请求</el-button>
                </div>
                <div v-if="apiTest.send.result" class="spd-test-result" :class="testResultClass(apiTest.send.result)">
                  <p class="spd-test-result-title">{{ testResultLabel(apiTest.send.result) }}</p>
                  <pre class="spd-code spd-code-result">{{ formatJson(apiTest.send.result) }}</pre>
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
import { getPublicSkillDetail } from '@/api/skill'
import request from '@/utils/request'
import MarkdownPreview from '@/components/MarkdownPreview'

function stripYamlFrontmatter(md) {
  const s = String(md || '').trim()
  if (!s.startsWith('---')) return s
  const end = s.indexOf('\n---', 3)
  if (end === -1) return s
  return s.slice(end + 4).trim()
}

export default {
  name: 'SkillPublishDetail',
  components: { MarkdownPreview },
  data() {
    return {
      loading: false,
      notFound: false,
      detail: null,
      testToken: '',
      apiTest: {
        login: { username: '', password: '', loading: false, result: null },
        upload: { file: null, fileName: '', loading: false, result: null },
        send: { message: '', sessionId: '', attachmentUrlsText: '', loading: false, result: null }
      }
    }
  },
  computed: {
    publishKey() {
      return this.$route.params.publishKey || ''
    },
    apiOrigin() {
      const base = process.env.VUE_APP_BASE_API || ''
      if (base.startsWith('http')) {
        try {
          return new URL(base).origin
        } catch (e) {
          return window.location.origin
        }
      }
      return window.location.origin
    },
    apiPrefix() {
      const base = (process.env.VUE_APP_BASE_API || '').replace(/\/+$/, '')
      return `${this.apiOrigin}${base}`
    },
    pageFullUrl() {
      if (!this.detail || !this.detail.pagePath) return ''
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      const path = String(this.detail.pagePath).replace(/^\//, '')
      return `${window.location.origin}${prefix}${path}`
    },
    heroTitle() {
      if (!this.detail) return '技能'
      return this.detail.displayName || this.detail.skillName || '技能'
    },
    heroDesc() {
      if (!this.detail || !this.detail.description) return ''
      const desc = String(this.detail.description).trim()
      const title = String(this.heroTitle).trim()
      if (!desc || desc === title) return ''
      return desc
    },
    heroMetaItems() {
      if (!this.detail) return []
      const items = []
      if (this.detail.publishedAt) {
        items.push({ key: 'time', label: `发布时间 ${this.formatTime(this.detail.publishedAt)}` })
      }
      if (this.detail.skillName) {
        items.push({ key: 'name', label: this.detail.skillName })
      }
      return items
    },
    skillMdRendered() {
      if (!this.detail || !this.detail.skillMdPreview) return ''
      return stripYamlFrontmatter(this.detail.skillMdPreview)
    },
    tagList() {
      const raw = this.detail && this.detail.tags
      if (!raw) return []
      return String(raw).split(/[,，]/).map(s => s.trim()).filter(Boolean)
    },
    loginPath() {
      return (this.detail && this.detail.loginPath) || '/ai/getToken'
    },
    uploadPath() {
      return (this.detail && this.detail.uploadPath) || '/common/upload'
    },
    sendPath() {
      return (this.detail && this.detail.chatSendPath) || '/public/skill/chat/send'
    },
    loginFullUrl() {
      return `${this.apiPrefix}${this.loginPath}`
    },
    uploadFullUrl() {
      return `${this.apiPrefix}${this.uploadPath}`
    },
    sendFullUrl() {
      return `${this.apiPrefix}${this.sendPath}?publishKey=${this.publishKey}`
    },
    loginExample() {
      return `POST ${this.apiPrefix}${this.loginPath}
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
    uploadExample() {
      return `curl -X POST '${this.apiPrefix}${this.uploadPath}' \\
  -F 'file=@/path/to/contract.pdf'`
    },
    uploadResponseExample() {
      return `{
  "code": 200,
  "fileName": "/profile/upload/2026/06/09/contract_xxx.pdf",
  "url": "http://host/profile/upload/2026/06/09/contract_xxx.pdf",
  "originalFilename": "contract.pdf"
}`
    },
    sendExample() {
      const url = `${this.apiPrefix}${this.sendPath}?publishKey=${this.publishKey}`
      return `curl -X POST '${url}' \\
  -H 'Authorization: Bearer {token}' \\
  -H 'Content-Type: application/json' \\
  -d '{
    "message": "请审核这份合同",
    "attachmentUrls": [
      "/profile/upload/2026/06/09/contract_xxx.pdf"
    ]
  }'

// sessionId 可选：不传则自动创建；多轮对话时回传上次响应的 sessionId`
    },
    responseExample() {
      return `{
  "code": 200,
  "data": {
    "sessionId": 1,
    "assistantMessage": {
      "id": 11,
      "role": "assistant",
      "content": "完整回答文本"
    },
    "replyToMessageId": 10,
    "elapsedMs": 1200
  }
}`
    }
  },
  created() {
    this.load()
  },
  methods: {
    load() {
      const key = this.publishKey
      if (!key) {
        this.notFound = true
        return
      }
      this.loading = true
      getPublicSkillDetail(key)
        .then(res => {
          if (res && res.code === 200 && res.data) {
            this.detail = res.data
            this.notFound = false
          } else if (res && res.code === 404) {
            this.notFound = true
            this.detail = null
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
    formatTime(t) {
      if (!t) return ''
      const d = new Date(t)
      if (Number.isNaN(d.getTime())) return String(t)
      return d.toLocaleString()
    },
    copyText(text) {
      const s = String(text || '')
      if (!s) return
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(s).then(() => {
          this.$message.success('已复制')
        }).catch(() => {
          this.$message.error('复制失败')
        })
      } else {
        this.$message.warning('当前环境不支持自动复制')
      }
    },
    openPage() {
      if (!this.detail || !this.detail.pagePath) return
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      const path = String(this.detail.pagePath).replace(/^\//, '')
      window.open(`${prefix}${path}`, '_blank')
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
    pickTestFile() {
      const el = this.$refs.uploadFileInput
      if (el) el.click()
    },
    onTestFileChange(ev) {
      const file = ev.target && ev.target.files && ev.target.files[0]
      this.apiTest.upload.file = file || null
      this.apiTest.upload.fileName = file ? file.name : ''
      if (ev.target) ev.target.value = ''
    },
    async testUpload() {
      const file = this.apiTest.upload.file
      if (!file) {
        this.$message.warning('请先选择文件')
        return
      }
      const formData = new FormData()
      formData.append('file', file)
      this.apiTest.upload.loading = true
      this.apiTest.upload.result = null
      try {
        const res = await request({
          url: this.uploadPath,
          method: 'post',
          headers: { isToken: false, repeatSubmit: false },
          data: formData
        })
        this.apiTest.upload.result = res
        const rel = res && res.fileName
        if (rel) {
          this.apiTest.send.attachmentUrlsText = rel
          this.$message.success('上传成功，fileName 已填入提问测试')
        }
      } catch (e) {
        this.apiTest.upload.result = this.formatTestError(e)
      } finally {
        this.apiTest.upload.loading = false
      }
    },
    async testSend() {
      if (!this.testToken) {
        this.$message.warning('请先完成 3.1 登录测试')
        return
      }
      const message = (this.apiTest.send.message || '').trim()
      if (!message) {
        this.$message.warning('请填写提问内容')
        return
      }
      const body = { message }
      const sid = (this.apiTest.send.sessionId || '').trim()
      if (sid) {
        const n = Number(sid)
        if (!Number.isNaN(n)) body.sessionId = n
      }
      const urlsText = (this.apiTest.send.attachmentUrlsText || '').trim()
      if (urlsText) {
        body.attachmentUrls = urlsText.split(/[,，]/).map(s => s.trim()).filter(Boolean)
      }
      this.apiTest.send.loading = true
      this.apiTest.send.result = null
      try {
        const res = await request({
          url: this.sendPath,
          method: 'post',
          params: { publishKey: this.publishKey },
          headers: {
            isToken: false,
            repeatSubmit: false,
            Authorization: 'Bearer ' + this.testToken
          },
          data: body,
          timeout: 1800000
        })
        this.apiTest.send.result = res
        const newSid = res && res.data && res.data.sessionId
        if (newSid != null) {
          this.apiTest.send.sessionId = String(newSid)
        }
      } catch (e) {
        this.apiTest.send.result = this.formatTestError(e)
      } finally {
        this.apiTest.send.loading = false
      }
    }
  }
}
</script>

<style scoped>
.skill-publish-doc {
  min-height: 100vh;
  background: #f0f2f5;
  color: #303133;
  box-sizing: border-box;
}

.spd-not-found {
  text-align: center;
  padding: 80px 16px;
  color: #909399;
}
.spd-not-found h1 {
  font-size: 48px;
  margin: 0 0 12px;
  color: #c0c4cc;
}

.spd-hero {
  background: linear-gradient(120deg, var(--skill-primary-hover) 0%, var(--skill-primary) 55%, #6366f1 100%);
  color: #fff;
  padding: 36px 20px 40px;
  position: relative;
  overflow: hidden;
}
.spd-hero::before {
  content: '';
  position: absolute;
  top: -40%;
  right: -8%;
  width: 360px;
  height: 360px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  pointer-events: none;
}
.spd-hero-inner {
  position: relative;
  z-index: 1;
  max-width: 1100px;
  margin: 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 32px;
}
.spd-hero-main {
  flex: 1;
  min-width: 0;
}
.spd-hero-badge {
  display: inline-block;
  margin: 0 0 14px;
  padding: 4px 12px;
  font-size: 12px;
  letter-spacing: 0.04em;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: 20px;
  backdrop-filter: blur(4px);
}
.spd-hero-title {
  margin: 0 0 12px;
  font-size: 30px;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: -0.02em;
}
.spd-hero-desc {
  margin: 0 0 16px;
  font-size: 15px;
  line-height: 1.65;
  color: rgba(255, 255, 255, 0.92);
  max-width: 560px;
}
.spd-hero-meta-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 0;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.78);
}
.spd-hero-meta-item {
  display: inline-flex;
  align-items: center;
}
.spd-hero-meta-dot {
  display: inline-block;
  width: 3px;
  height: 3px;
  margin: 0 10px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.5);
  vertical-align: middle;
}
.spd-hero-aside {
  flex: 0 0 auto;
}
.spd-hero-card {
  min-width: 168px;
  padding: 18px 20px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.2);
  backdrop-filter: blur(8px);
  text-align: center;
}
.spd-hero-card-label {
  margin: 0 0 6px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.75);
}
.spd-hero-card-value {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 0.02em;
}
.spd-hero-card-hint {
  margin: 0;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.65);
  line-height: 1.4;
}

.spd-layout {
  display: flex;
  max-width: 1100px;
  margin: 0 auto;
  padding: 24px 20px 48px;
  gap: 28px;
  align-items: flex-start;
}

.spd-toc {
  flex: 0 0 200px;
  position: sticky;
  top: 20px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 16px 14px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.spd-toc-title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}
.spd-toc-nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.spd-toc-link {
  display: block;
  padding: 6px 8px;
  font-size: 13px;
  color: #606266;
  text-decoration: none;
  border-radius: 4px;
  line-height: 1.4;
  transition: background 0.15s, color 0.15s;
}
.spd-toc-link:hover {
  background: #ecf5ff;
  color: #409eff;
}
.spd-toc-sub {
  padding-left: 20px;
  font-size: 12px;
  color: #909399;
}

.spd-main {
  flex: 1;
  min-width: 0;
}

.spd-section {
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  padding: 24px 26px 28px;
  margin-bottom: 20px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
  scroll-margin-top: 20px;
}
.spd-section-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}
.spd-section-num {
  font-size: 13px;
  font-weight: 700;
  color: #409eff;
  background: #ecf5ff;
  padding: 4px 10px;
  border-radius: 4px;
}
.spd-section-title {
  margin: 0;
  font-size: 20px;
  color: #303133;
}
.spd-lead {
  margin: 0 0 20px;
  font-size: 14px;
  line-height: 1.7;
  color: #606266;
}
.spd-block-label {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}
.spd-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
}
.spd-hint-tight {
  margin-top: 10px;
  margin-bottom: 0;
}

.spd-info-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px 20px;
  margin: 0 0 20px;
}
.spd-info-item dt {
  margin: 0 0 4px;
  font-size: 12px;
  color: #909399;
}
.spd-info-item dd {
  margin: 0;
  font-size: 14px;
  color: #303133;
  line-height: 1.5;
}
.spd-info-full {
  grid-column: 1 / -1;
}
.spd-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.spd-tag {
  font-size: 12px;
  padding: 2px 10px;
  background: #f4f4f5;
  border-radius: 12px;
  color: #606266;
}

.spd-md-preview {
  margin-top: 4px;
}
.spd-md-scroll {
  max-height: 480px;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 14px 16px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  background: #fafbfc;
}
.spd-md-scroll ::v-deep .markdown-preview-root {
  min-height: 0;
}
.spd-md-scroll ::v-deep .markdown-preview {
  font-size: 14px;
  line-height: 1.65;
  color: #303133;
}
.spd-md-scroll ::v-deep .markdown-preview h1 {
  font-size: 20px;
  margin: 0 0 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid #ebeef5;
}
.spd-md-scroll ::v-deep .markdown-preview h2 {
  font-size: 16px;
  margin: 18px 0 10px;
}
.spd-md-scroll ::v-deep .markdown-preview h3 {
  font-size: 15px;
  margin: 14px 0 8px;
}
.spd-md-scroll ::v-deep .markdown-preview p {
  margin: 0 0 10px;
}
.spd-md-scroll ::v-deep .markdown-preview ul,
.spd-md-scroll ::v-deep .markdown-preview ol {
  margin: 0 0 10px;
  padding-left: 22px;
}
.spd-md-scroll ::v-deep .markdown-preview pre {
  background: #f0f2f5;
  border-radius: 6px;
  padding: 10px 12px;
  font-size: 12px;
}
.spd-md-scroll ::v-deep .markdown-preview table {
  font-size: 13px;
  margin-bottom: 12px;
}

.spd-intro-card {
  display: flex;
  gap: 14px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 16px 18px;
  background: #fafbfc;
  margin-bottom: 24px;
}
.spd-intro-page {
  border-left: 3px solid #67c23a;
}
.spd-intro-api {
  border-left: 3px solid #409eff;
}
.spd-intro-icon {
  flex: 0 0 auto;
  font-size: 24px;
  line-height: 1;
  padding-top: 2px;
}
.spd-intro-body {
  flex: 1;
  min-width: 0;
}
.spd-intro-body h3 {
  margin: 0 0 6px;
  font-size: 15px;
  color: #303133;
}
.spd-intro-body p {
  margin: 0 0 10px;
  font-size: 13px;
  color: #606266;
}
.spd-intro-body ul {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
}

.spd-flow-block {
  margin-bottom: 22px;
}

.spd-page-diagram {
  display: flex;
  align-items: flex-start;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 20px 12px;
  background: #f8f9fb;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
}
.spd-diagram-step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  max-width: 160px;
}
.spd-diagram-box {
  width: 140px;
  min-height: 90px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.spd-diagram-label {
  font-size: 11px;
  color: #909399;
  text-align: center;
  line-height: 1.4;
}
.spd-diagram-arrow {
  font-size: 18px;
  color: #c0c4cc;
  padding-top: 36px;
}

.spd-mock-bar {
  display: flex;
  gap: 4px;
  margin-bottom: 6px;
}
.spd-mock-bar span {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #e4e7ed;
}
.spd-mock-url {
  font-size: 9px;
  color: #909399;
  background: #f5f7fa;
  padding: 4px 6px;
  border-radius: 3px;
  word-break: break-all;
  line-height: 1.3;
}
.spd-mock-login-title {
  font-size: 10px;
  color: #606266;
  margin-bottom: 6px;
  text-align: center;
}
.spd-mock-field {
  height: 10px;
  background: #f0f2f5;
  border-radius: 2px;
  margin-bottom: 5px;
}
.spd-mock-btn {
  font-size: 9px;
  text-align: center;
  background: #409eff;
  color: #fff;
  padding: 3px;
  border-radius: 3px;
  margin-top: 4px;
}
.spd-mock-chat-bubble {
  font-size: 9px;
  padding: 5px 7px;
  border-radius: 6px;
  margin-bottom: 5px;
  line-height: 1.3;
}
.spd-mock-user {
  background: #ecf5ff;
  color: #409eff;
  margin-left: 20px;
}
.spd-mock-ai {
  background: #f4f4f5;
  color: #606266;
  margin-right: 20px;
}

.spd-link-block {
  padding-top: 4px;
}
.spd-link-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.spd-link-row .el-input {
  flex: 1;
  min-width: 200px;
}

.spd-api-flow {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  padding: 16px;
  background: #f8f9fb;
  border-radius: 8px;
  border: 1px solid #ebeef5;
}
.spd-api-flow-step {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
}
.spd-api-flow-optional {
  color: #909399;
}
.spd-api-flow-num {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #409eff;
  color: #fff;
  font-size: 11px;
  font-weight: 600;
}
.spd-api-flow-optional .spd-api-flow-num {
  background: #c0c4cc;
}
.spd-api-flow-line {
  width: 20px;
  height: 2px;
  background: #dcdfe6;
  flex-shrink: 0;
}

/* API 接口卡片 */
.spd-endpoint {
  margin-top: 20px;
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  overflow: hidden;
  background: #fff;
}
.spd-endpoint-head {
  padding: 16px 18px;
  background: linear-gradient(180deg, #f8fafc 0%, #fff 100%);
  border-bottom: 1px solid #ebeef5;
}
.spd-endpoint-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.spd-endpoint-index {
  font-size: 12px;
  font-weight: 700;
  color: #409eff;
  background: #ecf5ff;
  padding: 2px 8px;
  border-radius: 4px;
}
.spd-endpoint-name {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.spd-endpoint-badge {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 10px;
}
.spd-endpoint-badge-open {
  background: #f0f9eb;
  color: #67c23a;
  border: 1px solid #e1f3d8;
}
.spd-endpoint-badge-auth {
  background: #fdf6ec;
  color: #e6a23c;
  border: 1px solid #faecd8;
}
.spd-endpoint-badge-optional {
  background: #f4f4f5;
  color: #909399;
  border: 1px solid #e9e9eb;
}
.spd-endpoint-url-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.spd-method {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 700;
  padding: 4px 10px;
  border-radius: 4px;
  letter-spacing: 0.03em;
}
.spd-method-post {
  background: #409eff;
  color: #fff;
}
.spd-endpoint-url {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: #303133;
  background: #f5f7fa;
  padding: 6px 10px;
  border-radius: 4px;
  border: 1px solid #e4e7ed;
  word-break: break-all;
}
.spd-copy-btn {
  flex-shrink: 0;
  padding: 0 4px !important;
  font-size: 12px !important;
}
.spd-endpoint-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: #909399;
}

.spd-endpoint-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0;
  border-bottom: 1px solid #ebeef5;
}
.spd-endpoint-col {
  padding: 16px 18px;
}
.spd-endpoint-col:first-child {
  border-right: 1px solid #ebeef5;
}
.spd-endpoint-col-title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.spd-param-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  margin-bottom: 12px;
}
.spd-param-table th {
  text-align: left;
  padding: 6px 8px;
  background: #f5f7fa;
  color: #606266;
  font-weight: 600;
  border: 1px solid #ebeef5;
}
.spd-param-table td {
  padding: 6px 8px;
  color: #606266;
  border: 1px solid #ebeef5;
  vertical-align: top;
}
.spd-param-table td:first-child {
  font-family: 'SF Mono', Menlo, monospace;
  font-size: 11px;
  color: #409eff;
}
.spd-required {
  color: #f56c6c;
  font-weight: 600;
  font-size: 11px;
}
.spd-optional {
  color: #909399;
  font-size: 11px;
}
.spd-optional-text {
  color: #909399;
  font-size: 11px;
  font-weight: normal;
}

.spd-code-box {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  overflow: hidden;
}
.spd-code-box-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 10px;
  background: #f5f7fa;
  border-bottom: 1px solid #e4e7ed;
  font-size: 12px;
  color: #606266;
}
.spd-code-box .spd-code {
  margin: 0;
  border-radius: 0;
  border: none;
}
.spd-code-light {
  background: #f8fafc !important;
  color: #303133 !important;
  font-size: 11px !important;
}

.spd-endpoint-test {
  padding: 14px 18px 16px;
  background: #fafbfc;
}
.spd-endpoint-test-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}
.spd-endpoint-test-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #409eff;
  color: #fff;
  font-size: 9px;
}
.spd-token-chip {
  font-size: 11px;
  font-weight: normal;
  padding: 2px 8px;
  border-radius: 10px;
  background: #f0f9eb;
  color: #67c23a;
}
.spd-test-warn-inline {
  font-size: 11px;
  font-weight: normal;
  color: #e6a23c;
}
.spd-test-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.spd-test-field label {
  font-size: 12px;
  color: #606266;
  font-weight: 500;
}
.spd-test-result-ok {
  border-left: 3px solid #67c23a;
}
.spd-test-result-err {
  border-left: 3px solid #f56c6c;
}
.spd-test-result-ok .spd-test-result-title {
  color: #67c23a;
}
.spd-test-result-err .spd-test-result-title {
  color: #f56c6c;
}

.spd-code {
  margin: 0 0 10px;
  padding: 14px 16px;
  background: #1e1e2e;
  color: #cdd6f4;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.55;
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-all;
  font-family: 'SF Mono', 'Menlo', 'Monaco', 'Consolas', monospace;
}
.spd-code-plain {
  background: #f8f9fb;
  color: #303133;
  border: 1px solid #e4e7ed;
}
.spd-code-response {
  margin-top: 4px;
  margin-bottom: 16px;
  font-size: 11px;
}
.spd-code-result {
  margin: 0;
  max-height: 320px;
  overflow: auto;
  font-size: 11px;
}

.spd-field-list {
  margin: 0 0 10px;
  display: grid;
  gap: 8px;
}
.spd-field-item {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 8px;
  font-size: 13px;
  line-height: 1.5;
}
.spd-field-item dt {
  margin: 0;
  color: #606266;
  font-weight: 600;
}
.spd-field-item dd {
  margin: 0;
  color: #909399;
}

.spd-test-form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.spd-test-form-col {
  flex-direction: column;
  align-items: stretch;
}
.spd-test-input {
  width: 160px;
}
.spd-test-input-full {
  width: 100%;
}
.spd-test-file-name {
  font-size: 12px;
  color: #606266;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.spd-file-input {
  display: none;
}
.spd-test-result {
  margin-top: 12px;
  padding: 10px 12px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}
.spd-test-result-title {
  margin: 0 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: #303133;
}

code {
  padding: 1px 5px;
  background: #f4f4f5;
  border-radius: 3px;
  font-size: 12px;
  color: #e6a23c;
}

@media (max-width: 860px) {
  .spd-hero-inner {
    flex-direction: column;
    align-items: stretch;
    gap: 20px;
  }
  .spd-hero-title {
    font-size: 24px;
  }
  .spd-hero-card {
    display: flex;
    align-items: center;
    justify-content: space-between;
    text-align: left;
    gap: 12px;
    min-width: 0;
  }
  .spd-hero-card-label,
  .spd-hero-card-hint {
    margin: 0;
  }
  .spd-hero-card-value {
    margin: 0;
    flex-shrink: 0;
  }
  .spd-layout {
    flex-direction: column;
  }
  .spd-toc {
    position: static;
    width: 100%;
    flex: none;
  }
  .spd-toc-nav {
    flex-direction: row;
    flex-wrap: wrap;
    gap: 4px;
  }
  .spd-toc-sub {
    display: none;
  }
  .spd-info-grid {
    grid-template-columns: 1fr;
  }
  .spd-endpoint-grid {
    grid-template-columns: 1fr;
  }
  .spd-endpoint-col:first-child {
    border-right: none;
    border-bottom: 1px solid #ebeef5;
  }
  .spd-param-table {
    font-size: 11px;
  }
  .spd-diagram-arrow {
    display: none;
  }
  .spd-page-diagram {
    flex-direction: column;
    align-items: center;
  }
}
</style>
