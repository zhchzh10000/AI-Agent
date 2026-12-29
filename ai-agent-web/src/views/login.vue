<template>
  <div class="login">
    <div class="login-bg" aria-hidden="true">
      <div class="login-bg-base"></div>
      <div class="login-bg-aurora"></div>
      <div class="login-bg-perspective"></div>
      <div class="login-bg-circuit"></div>
      <div class="login-bg-circuit-flow"></div>
      <div class="login-bg-mesh"></div>
      <div class="login-bg-beams">
        <span class="beam beam-1"></span>
        <span class="beam beam-2"></span>
      </div>
      <div class="login-bg-particles">
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
        <span class="particle"></span>
      </div>
      <div class="login-bg-flow">
        <span class="flow-dot"></span>
        <span class="flow-dot"></span>
        <span class="flow-dot"></span>
        <span class="flow-dot"></span>
      </div>
      <div class="login-bg-scanline"></div>
      <div class="login-bg-orb login-bg-orb-1"></div>
      <div class="login-bg-orb login-bg-orb-2"></div>
      <div class="login-bg-orb login-bg-orb-3"></div>
    </div>

    <!-- 页面装饰层：边角信息 + 侧栏 + 底栏 -->
    <div class="login-decor" aria-hidden="true">
      <div class="decor-corner decor-tl">
        <span class="decor-dot decor-dot-green"></span>
        <div class="decor-corner-text">
          <span class="decor-tag-sm">SYS</span>
          <span class="decor-val">ONLINE</span>
        </div>
      </div>
      <div class="decor-corner decor-tr">
        <div class="decor-corner-text decor-align-r">
          <span class="decor-tag-sm">SECURE</span>
          <span class="decor-val">TLS 1.3</span>
        </div>
      </div>
      <div class="decor-corner decor-bl">
        <div class="decor-corner-text">
          <span class="decor-tag-sm">ENGINE</span>
          <span class="decor-val">RAG + LLM</span>
        </div>
      </div>
      <div class="decor-corner decor-br">
        <div class="decor-corner-text decor-align-r">
          <span class="decor-tag-sm">LATENCY</span>
          <span class="decor-val">~12ms</span>
        </div>
      </div>

      <div class="decor-footer">
        <span>Enterprise AI Platform</span>
        <span class="decor-sep">|</span>
        <span>知识库 · 智能体 · 检索增强</span>
      </div>
    </div>

    <div class="login-stage">
      <div class="login-unified">
        <!-- 左：品牌 + 核心能力 -->
        <aside class="login-brand">
          <div class="brand-logo">
            <img v-if="siteLogo" :src="siteLogo" class="logo-img" alt="">
            <svg-icon v-else icon-class="智能体" class="logo-icon" />
          </div>
          <h1 class="brand-title">{{ title }}</h1>
          <p class="brand-slogan">AI 智能体 · 开启智能协作</p>
          <ul class="feature-list">
            <li class="feature-item">
              <span class="feature-num">01</span>
              <div class="feature-text">
                <p class="feature-title">知识库检索</p>
                <p class="feature-desc">语义向量 + 混合召回</p>
              </div>
            </li>
            <li class="feature-item">
              <span class="feature-num">02</span>
              <div class="feature-text">
                <p class="feature-title">智能体编排</p>
                <p class="feature-desc">多 Agent 协同对话</p>
              </div>
            </li>
            <li class="feature-item">
              <span class="feature-num">03</span>
              <div class="feature-text">
                <p class="feature-title">企业权限</p>
                <p class="feature-desc">部门级 RBAC 管控</p>
              </div>
            </li>
          </ul>
        </aside>

        <!-- 右：登录表单 -->
        <div class="login-panel">
          <div class="panel-header">
            <h2 class="panel-heading">欢迎登录</h2>
            <p class="panel-subheading">请输入账号信息以继续</p>
          </div>
          <el-form ref="loginForm" :model="loginForm" :rules="loginRules" class="login-form">
            <el-form-item prop="username">
              <label class="field-label">账号</label>
              <el-input v-model="loginForm.username" type="text" auto-complete="off" placeholder="请输入账号">
                <svg-icon slot="prefix" icon-class="user" class="el-input__icon input-icon" />
              </el-input>
            </el-form-item>
            <el-form-item prop="password">
              <label class="field-label">密码</label>
              <el-input v-model="loginForm.password" type="password" autocomplete="current-password" placeholder="请输入密码" @keyup.enter.native="handleLogin">
                <svg-icon slot="prefix" icon-class="password" class="el-input__icon input-icon" />
              </el-input>
            </el-form-item>
            <el-form-item prop="code" v-if="captchaEnabled" class="captcha-item">
              <label class="field-label">验证码</label>
              <div class="captcha-row">
                <el-input v-model="loginForm.code" auto-complete="off" placeholder="请输入验证码" @keyup.enter.native="handleLogin">
                  <svg-icon slot="prefix" icon-class="validCode" class="el-input__icon input-icon" />
                </el-input>
                <div class="login-code" @click="getCode">
                  <img :src="codeUrl" class="login-code-img" alt="验证码" />
                </div>
              </div>
            </el-form-item>
            <div class="login-form-footer">
              <el-checkbox v-model="loginForm.rememberMe" class="login-remember">记住用户名</el-checkbox>
            </div>
            <el-form-item class="submit-item">
              <el-button :loading="loading" size="medium" class="login-btn" @click.native.prevent="handleLogin">
                <span v-if="!loading">登 录</span>
                <span v-else>登 录 中...</span>
              </el-button>
              <div class="login-register" v-if="register">
                <router-link class="link-type" :to="'/register'">立即注册</router-link>
              </div>
            </el-form-item>
          </el-form>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import { getCodeImg } from "@/api/login"
import Cookies from "js-cookie"
import { resolveResourceUrl } from '@/utils/resourceUrl'
import {
  setPublicChatSessionOnly,
  isPublicChatSessionOnly,
  getPublicChatReturnPath,
  isPublicChatRoutePath
} from '@/utils/publicChatSession'

export default {
  name: "Login",
  data() {
    return {
      codeUrl: "",
      loginForm: {
        username: "",
        password: "",
        rememberMe: false,
        code: "",
        uuid: ""
      },
      loginRules: {
        username: [
          { required: true, trigger: "blur", message: "请输入您的账号" }
        ],
        password: [
          { required: true, trigger: "blur", message: "请输入您的密码" }
        ],
        code: [{ required: true, trigger: "change", message: "请输入验证码" }]
      },
      loading: false,
      captchaEnabled: true,
      register: false,
      redirect: undefined
    }
  },
  computed: {
    /** 站点名称：系统管理 → 站点外观可配置，未配置时回退编译期默认值 */
    title() {
      return (this.$store.state.site && this.$store.state.site.name) || process.env.VUE_APP_TITLE || 'AI-Agent'
    },
    /** 站点 Logo：未上传时使用默认图标 */
    siteLogo() {
      const logo = this.$store.state.site && this.$store.state.site.logo
      return logo ? resolveResourceUrl(logo) : ''
    }
  },
  watch: {
    $route: {
      handler: function(route) {
        this.redirect = route.query && route.query.redirect
      },
      immediate: true
    }
  },
  created() {
    this.getCode()
    this.getCookie()
  },
  methods: {
    getCode() {
      getCodeImg().then(res => {
        this.captchaEnabled = res.captchaEnabled === undefined ? true : res.captchaEnabled
        if (this.captchaEnabled) {
          this.codeUrl = "data:image/gif;base64," + res.img
          this.loginForm.uuid = res.uuid
        }
      })
    },
    getCookie() {
      const username = Cookies.get("username")
      Cookies.remove("password")
      const rememberMe = Cookies.get('rememberMe')
      this.loginForm = {
        username: username === undefined ? this.loginForm.username : username,
        password: this.loginForm.password,
        rememberMe: rememberMe === undefined ? false : Boolean(rememberMe)
      }
    },
    handleLogin() {
      this.$refs.loginForm.validate(valid => {
        if (valid) {
          this.loading = true
          if (this.loginForm.rememberMe) {
            Cookies.set("username", this.loginForm.username, { expires: 30 })
            Cookies.set('rememberMe', this.loginForm.rememberMe, { expires: 30 })
          } else {
            Cookies.remove("username")
            Cookies.remove("password")
            Cookies.remove('rememberMe')
          }
          this.$store.dispatch("Login", this.loginForm).then(() => {
            let r = this.redirect
            if (!r && isPublicChatSessionOnly()) {
              r = getPublicChatReturnPath()
            }
            if (!r) r = '/'
            if (r === '/' && isPublicChatSessionOnly()) {
              r = getPublicChatReturnPath()
            }
            const isPublicReturn = isPublicChatRoutePath(r)
            setPublicChatSessionOnly(isPublicReturn)
            this.$router.push(r.startsWith('/') ? r : `/${r}`).catch(() => {})
          }).catch(() => {
            this.loading = false
            if (this.captchaEnabled) {
              this.getCode()
            }
          })
        }
      })
    }
  }
}
</script>

<style rel="stylesheet/scss" lang="scss" scoped>
$accent: #6366f1;
$accent-hover: #4f46e5;
$accent-dim: rgba(99, 102, 241, 0.1);
$accent-soft: #818cf8;
$text: #1e1b2e;
$text-muted: #64748b;

.login {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  min-height: 100dvh;
  padding: 24px 16px 48px;
  box-sizing: border-box;
  overflow: hidden;
}

/* ── 背景：深色科技场景（边缘可见，中心留给卡片） ── */
.login-bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  overflow: hidden;

  &::after {
    content: "";
    position: absolute;
    inset: 0;
    background: radial-gradient(
      ellipse 58% 52% at 50% 48%,
      rgba(26, 32, 48, 0.28) 0%,
      transparent 72%
    );
    pointer-events: none;
  }
}

.login-bg-base {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(ellipse 70% 55% at 50% 0%, rgba(255, 255, 255, 0.045) 0%, transparent 58%),
    radial-gradient(ellipse 60% 45% at 80% 15%, rgba(99, 102, 241, 0.18) 0%, transparent 55%),
    radial-gradient(ellipse 50% 40% at 15% 85%, rgba(129, 140, 248, 0.14) 0%, transparent 50%),
    linear-gradient(165deg, #1a2030 0%, #242b3d 48%, #1e2435 100%);
}

/* 旋转极光 */
.login-bg-aurora {
  position: absolute;
  inset: -50%;
  background: conic-gradient(
    from 0deg at 50% 50%,
    transparent 0deg,
    rgba(99, 102, 241, 0.1) 70deg,
    transparent 140deg,
    rgba(129, 140, 248, 0.08) 220deg,
    transparent 300deg,
    transparent 360deg
  );
  animation: auroraSpin 50s linear infinite;
  mask-image: radial-gradient(ellipse 65% 65% at 50% 50%, black 0%, transparent 75%);
  -webkit-mask-image: radial-gradient(ellipse 65% 65% at 50% 50%, black 0%, transparent 75%);
  pointer-events: none;
}

/* 底部透视网格 */
.login-bg-perspective {
  position: absolute;
  left: -50%;
  bottom: -6%;
  width: 200%;
  height: 52%;
  background-image:
    linear-gradient(rgba(99, 102, 241, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(99, 102, 241, 0.07) 1px, transparent 1px);
  background-size: 52px 52px;
  transform: perspective(460px) rotateX(66deg);
  transform-origin: center top;
  mask-image: linear-gradient(to top, rgba(0, 0, 0, 0.9) 0%, transparent 85%);
  -webkit-mask-image: linear-gradient(to top, rgba(0, 0, 0, 0.9) 0%, transparent 85%);
  animation: gridPulse 7s ease-in-out infinite, gridScroll 18s linear infinite;
}

/* 电路线条（边缘亮、中心淡，不跟卡片撞色） */
.login-bg-circuit {
  position: absolute;
  inset: 0;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 1440 900'%3E%3Cdefs%3E%3ClinearGradient id='f1' x1='0%25' y1='0%25' x2='100%25' y2='0%25'%3E%3Cstop offset='0%25' stop-color='%2306b6d4' stop-opacity='0'/%3E%3Cstop offset='50%25' stop-color='%2306b6d4'/%3E%3Cstop offset='100%25' stop-color='%2306b6d4' stop-opacity='0'/%3E%3C/linearGradient%3E%3Cfilter id='gl'%3E%3CfeGaussianBlur stdDeviation='2'/%3E%3C/filter%3E%3C/defs%3E%3Cg fill='none' stroke='%2306b6d4' stroke-opacity='.06' stroke-width='1'%3E%3Cpath d='M0 150h1440M0 300h1440M0 450h1440M0 600h1440M0 750h1440'/%3E%3Cpath d='M180 0v900M360 0v900M540 0v900M720 0v900M900 0v900M1080 0v900M1260 0v900'/%3E%3C/g%3E%3Cg stroke='%237c3aed' stroke-opacity='.28' stroke-width='1.5' fill='none'%3E%3Cpath d='M80 120 H360 V280 H640 V120 H920 V360 H1200'/%3E%3Cpath d='M200 620 H440 V760 H800 V620 H1060 V800'/%3E%3Cpath d='M320 40 V220 H560 V400 H880 V260 H1160 V440'/%3E%3C/g%3E%3Cg stroke='%2306b6d4' stroke-opacity='.2' stroke-width='1' stroke-dasharray='5 8' fill='none'%3E%3Cpath d='M360 280 H520 V440 H760'/%3E%3Cpath d='M440 760 H620 V620 H880'/%3E%3C/g%3E%3Cg stroke='url(%23f1)' stroke-width='1.5' fill='none' opacity='.35'%3E%3Cpath d='M140 200 H480'/%3E%3Cpath d='M820 580 H1180'/%3E%3C/g%3E%3Cg filter='url(%23gl)' opacity='.5'%3E%3Ccircle cx='360' cy='280' r='5' fill='%2306b6d4'/%3E%3Ccircle cx='640' cy='120' r='4' fill='%237c3aed'/%3E%3Ccircle cx='920' cy='360' r='5' fill='%2306b6d4'/%3E%3Ccircle cx='800' cy='620' r='4' fill='%237c3aed'/%3E%3Ccircle cx='560' cy='400' r='3.5' fill='%2322d3ee'/%3E%3C/g%3E%3Cg fill='%23fff' opacity='.45'%3E%3Ccircle cx='360' cy='280' r='1.5'/%3E%3Ccircle cx='920' cy='360' r='1.5'/%3E%3Ccircle cx='800' cy='620' r='1.2'/%3E%3C/g%3E%3C/svg%3E");
  opacity: 0.28;
  background-size: cover;
  background-position: center;
  mask-image: radial-gradient(
    ellipse 72% 68% at 50% 50%,
    transparent 0%,
    transparent 40%,
    rgba(0, 0, 0, 0.35) 56%,
    black 82%
  );
  -webkit-mask-image: radial-gradient(
    ellipse 72% 68% at 50% 50%,
    transparent 0%,
    transparent 40%,
    rgba(0, 0, 0, 0.35) 56%,
    black 82%
  );
  animation: circuitShift 32s ease-in-out infinite;
}

/* 电路线条上的流动虚线 */
.login-bg-circuit-flow {
  position: absolute;
  inset: 0;
  opacity: 0.12;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 1440 900'%3E%3Cg fill='none' stroke='%2306b6d4' stroke-width='1.5' stroke-dasharray='8 16' opacity='.3'%3E%3Cpath d='M80 120 H360 V280 H640 V120 H920 V360 H1200'/%3E%3Cpath d='M200 620 H440 V760 H800 V620 H1060 V800'/%3E%3Cpath d='M140 200 H480'/%3E%3Cpath d='M820 580 H1180'/%3E%3C/g%3E%3C/svg%3E");
  background-size: cover;
  background-position: center;
  animation: dashFlow 6s linear infinite;
  mask-image: radial-gradient(
    ellipse 72% 68% at 50% 50%,
    transparent 0%,
    transparent 40%,
    rgba(0, 0, 0, 0.35) 56%,
    black 82%
  );
  -webkit-mask-image: radial-gradient(
    ellipse 72% 68% at 50% 50%,
    transparent 0%,
    transparent 40%,
    rgba(0, 0, 0, 0.35) 56%,
    black 82%
  );
  pointer-events: none;
}

.login-bg-mesh {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(148, 163, 184, 0.045) 1px, transparent 1px),
    linear-gradient(90deg, rgba(148, 163, 184, 0.045) 1px, transparent 1px);
  background-size: 56px 56px;
  mask-image: radial-gradient(
    ellipse 82% 78% at 50% 50%,
    transparent 0%,
    transparent 42%,
    rgba(0, 0, 0, 0.35) 62%,
    black 90%
  );
  -webkit-mask-image: radial-gradient(
    ellipse 82% 78% at 50% 50%,
    transparent 0%,
    transparent 42%,
    rgba(0, 0, 0, 0.35) 62%,
    black 90%
  );
}

/* 斜向光束 */
.login-bg-beams {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  mask-image: radial-gradient(ellipse 85% 80% at 50% 50%, black 0%, transparent 75%);
  -webkit-mask-image: radial-gradient(ellipse 85% 80% at 50% 50%, black 0%, transparent 75%);
}

.beam {
  position: absolute;
  mix-blend-mode: screen;
  opacity: 0.1;
}

.beam-1 {
  width: 160%;
  height: 40%;
  top: 5%;
  left: -30%;
  background: linear-gradient(115deg, transparent 42%, rgba(99, 102, 241, 0.08) 48%, rgba(129, 140, 248, 0.1) 52%, transparent 58%);
  transform: rotate(-6deg);
  animation: beamSweep 14s ease-in-out infinite;
}

.beam-2 {
  width: 150%;
  height: 35%;
  bottom: 10%;
  right: -25%;
  background: linear-gradient(295deg, transparent 40%, rgba(129, 140, 248, 0.06) 47%, rgba(99, 102, 241, 0.08) 53%, transparent 60%);
  transform: rotate(5deg);
  animation: beamSweep2 14s ease-in-out infinite;
  animation-delay: -7s;
}

/* 浮动粒子 */
.login-bg-particles {
  position: absolute;
  inset: 0;
  pointer-events: none;
  mask-image: radial-gradient(ellipse 90% 85% at 50% 50%, black 0%, transparent 78%);
  -webkit-mask-image: radial-gradient(ellipse 90% 85% at 50% 50%, black 0%, transparent 78%);
}

.particle {
  position: absolute;
  width: 2px;
  height: 2px;
  border-radius: 50%;
  background: #818cf8;
  box-shadow: 0 0 4px rgba(129, 140, 248, 0.35);
  opacity: 0.5;
  animation: particleFloat 12s ease-in-out infinite;

  &:nth-child(1)  { left: 8%;  top: 15%; animation-duration: 14s; animation-delay: 0s; }
  &:nth-child(2)  { left: 18%; top: 72%; animation-duration: 11s; animation-delay: -2s; background: #94a3b8; box-shadow: none; }
  &:nth-child(3)  { left: 82%; top: 20%; animation-duration: 16s; animation-delay: -4s; }
  &:nth-child(4)  { left: 92%; top: 65%; animation-duration: 13s; animation-delay: -1s; background: #94a3b8; box-shadow: none; }
  &:nth-child(5)  { left: 5%;  top: 45%; animation-duration: 18s; animation-delay: -6s; }
  &:nth-child(6)  { left: 95%; top: 38%; animation-duration: 15s; animation-delay: -3s; background: #94a3b8; box-shadow: none; }
  &:nth-child(7)  { left: 12%; top: 88%; animation-duration: 12s; animation-delay: -8s; }
  &:nth-child(8)  { left: 78%; top: 82%; animation-duration: 17s; animation-delay: -5s; background: #6366f1; box-shadow: 0 0 3px rgba(99, 102, 241, 0.3); }
  &:nth-child(9)  { left: 25%; top: 8%;  animation-duration: 19s; animation-delay: -7s; background: #94a3b8; box-shadow: none; }
  &:nth-child(10) { left: 70%; top: 12%; animation-duration: 14s; animation-delay: -9s; }
  &:nth-child(11) { left: 88%; top: 48%; animation-duration: 16s; animation-delay: -2.5s; width: 3px; height: 3px; }
  &:nth-child(12) { left: 6%;  top: 28%; animation-duration: 13s; animation-delay: -11s; background: #94a3b8; box-shadow: none; }
}

/* 节点间数据脉冲 */
.login-bg-flow {
  position: absolute;
  inset: 0;
  pointer-events: none;
  mask-image: radial-gradient(ellipse 80% 75% at 50% 50%, black 0%, transparent 72%);
  -webkit-mask-image: radial-gradient(ellipse 80% 75% at 50% 50%, black 0%, transparent 72%);
}

.flow-dot {
  position: absolute;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: #818cf8;
  box-shadow: 0 0 6px 1px rgba(129, 140, 248, 0.25);
  opacity: 0.6;

  &:nth-child(1) {
    animation: flowPath1 8s linear infinite;
  }
  &:nth-child(2) {
    background: #6366f1;
    box-shadow: 0 0 6px 1px rgba(99, 102, 241, 0.25);
    animation: flowPath2 10s linear infinite;
    animation-delay: -3s;
  }
  &:nth-child(3) {
    width: 3px;
    height: 3px;
    animation: flowPath3 9s linear infinite;
    animation-delay: -5s;
  }
  &:nth-child(4) {
    background: #94a3b8;
    box-shadow: none;
    animation: flowPath4 11s linear infinite;
    animation-delay: -2s;
  }
}

.login-bg-scanline {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    to bottom,
    transparent 0%,
    rgba(6, 182, 212, 0.03) 49%,
    rgba(6, 182, 212, 0.08) 50%,
    rgba(6, 182, 212, 0.03) 51%,
    transparent 100%
  );
  background-size: 100% 6px;
  animation: scanMove 10s linear infinite;
  opacity: 0.5;
  pointer-events: none;
  mask-image: radial-gradient(ellipse 80% 80% at 50% 50%, black 0%, transparent 70%);
  -webkit-mask-image: radial-gradient(ellipse 80% 80% at 50% 50%, black 0%, transparent 70%);
}

.login-bg-orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(100px);
  pointer-events: none;
}

.login-bg-orb-1 {
  width: 480px;
  height: 480px;
  top: -16%;
  left: 50%;
  margin-left: -240px;
  background: rgba(99, 102, 241, 0.22);
  animation: orbDrift1 24s ease-in-out infinite;
}

.login-bg-orb-2 {
  width: 360px;
  height: 360px;
  bottom: -10%;
  right: 5%;
  background: rgba(129, 140, 248, 0.14);
  animation: orbDrift2 24s ease-in-out infinite;
  animation-delay: -12s;
}

.login-bg-orb-3 {
  width: 280px;
  height: 280px;
  top: 25%;
  left: -5%;
  background: rgba(99, 102, 241, 0.12);
  animation: orbDrift2 20s ease-in-out infinite;
  animation-delay: -6s;
}

@keyframes baseShift {
  0%, 100% { filter: hue-rotate(0deg) brightness(1); }
  50% { filter: hue-rotate(8deg) brightness(1.05); }
}

@keyframes auroraSpin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

@keyframes gridPulse {
  0%, 100% { opacity: 0.85; }
  50% { opacity: 1; }
}

@keyframes gridScroll {
  0% { background-position: 0 0, 0 0; }
  100% { background-position: 0 52px, 52px 0; }
}

@keyframes dashFlow {
  0%, 100% { opacity: 0.35; }
  50% { opacity: 0.55; }
}

@keyframes meshDrift {
  0% { background-position: 0 0, 0 0; }
  100% { background-position: 40px 40px, 40px 40px; }
}

@keyframes beamSweep {
  0%, 100% { opacity: 0.12; transform: rotate(-6deg) translateX(0); }
  50% { opacity: 0.28; transform: rotate(-6deg) translateX(24px); }
}

@keyframes beamSweep2 {
  0%, 100% { opacity: 0.12; transform: rotate(5deg) translateX(0); }
  50% { opacity: 0.28; transform: rotate(5deg) translateX(-24px); }
}

@keyframes particleFloat {
  0%, 100% { transform: translate(0, 0) scale(1); opacity: 0.2; }
  25% { transform: translate(8px, -20px) scale(1.2); opacity: 0.45; }
  50% { transform: translate(-6px, -36px) scale(0.9); opacity: 0.35; }
  75% { transform: translate(12px, -18px) scale(1.1); opacity: 0.4; }
}

@keyframes flowPath1 {
  0% { left: 5%; top: 13%; opacity: 0; }
  10% { opacity: 1; }
  35% { left: 25%; top: 31%; }
  55% { left: 44%; top: 13%; }
  80% { left: 64%; top: 31%; opacity: 1; }
  100% { left: 80%; top: 13%; opacity: 0; }
}

@keyframes flowPath2 {
  0% { left: 88%; top: 22%; opacity: 0; }
  10% { opacity: 1; }
  40% { left: 64%; top: 13%; }
  65% { left: 44%; top: 40%; }
  90% { left: 14%; top: 69%; opacity: 1; }
  100% { left: 5%; top: 78%; opacity: 0; }
}

@keyframes flowPath3 {
  0% { left: 22%; top: 5%; opacity: 0; }
  15% { opacity: 1; }
  50% { left: 39%; top: 24%; }
  85% { left: 56%; top: 44%; opacity: 1; }
  100% { left: 64%; top: 52%; opacity: 0; }
}

@keyframes flowPath4 {
  0% { left: 75%; top: 75%; opacity: 0; }
  12% { opacity: 1; }
  45% { left: 55%; top: 62%; }
  70% { left: 30%; top: 69%; }
  100% { left: 14%; top: 78%; opacity: 0; }
}

@keyframes hudPulse {
  0%, 100% { opacity: 0.75; }
  50% { opacity: 1; }
}

@keyframes circuitShift {
  0%, 100% { transform: scale(1); opacity: 0.95; }
  50% { transform: scale(1.012); opacity: 1; }
}

@keyframes scanMove {
  0% { background-position: 0 -100%; }
  100% { background-position: 0 100vh; }
}

@keyframes accentFlow {
  0%, 100% { background-position: 0 0; }
  50% { background-position: 0 100%; }
}

@keyframes orbDrift1 {
  0%, 100% { opacity: 0.85; transform: scale(1); }
  50% { opacity: 1; transform: scale(1.06); }
}

@keyframes orbDrift2 {
  0%, 100% { transform: translate(0, 0); opacity: 0.8; }
  50% { transform: translate(-14px, -10px); opacity: 1; }
}

/* ── 页面装饰 ── */
.login-decor {
  position: absolute;
  inset: 0;
  z-index: 1;
  pointer-events: none;
}

.decor-corner {
  position: absolute;
  display: flex;
  align-items: center;
  gap: 8px;
  opacity: 0.55;
  animation: hudPulse 4s ease-in-out infinite;
}

.decor-tl { top: 3.5%; left: 3.5%; animation-delay: 0s; }
.decor-tr { top: 3.5%; right: 3.5%; animation-delay: -1s; }
.decor-bl { bottom: 8%; left: 3.5%; animation-delay: -2s; }
.decor-br { bottom: 8%; right: 3.5%; animation-delay: -3s; }

.decor-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex-shrink: 0;
}

.decor-dot-green {
  background: #22c55e;
  box-shadow: 0 0 4px rgba(34, 197, 94, 0.35);
  animation: dotBlink 3s ease-in-out infinite;
}

.decor-corner-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.decor-align-r {
  align-items: flex-end;
}

.decor-tag-sm {
  font-family: "SF Mono", "Menlo", "Consolas", monospace;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.14em;
  color: rgba(100, 116, 139, 0.7);
}

.decor-val {
  font-family: "SF Mono", "Menlo", "Consolas", monospace;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: rgba(148, 163, 184, 0.55);
}

.decor-footer {
  position: absolute;
  bottom: 3%;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: rgba(100, 116, 139, 0.45);
  white-space: nowrap;
}

.decor-sep {
  color: rgba(63, 63, 70, 0.8);
}

/* ── 双栏一体卡片 ── */
.login-stage {
  position: relative;
  z-index: 2;
  width: 100%;
  max-width: 720px;
  padding: 0 16px;
}

.login-unified {
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  align-items: stretch;
  border-radius: 16px;
  overflow: hidden;
  background: #fafbfc;
  border: 1px solid rgba(255, 255, 255, 0.08);
  box-shadow:
    0 24px 48px -12px rgba(0, 0, 0, 0.45),
    0 0 0 1px rgba(99, 102, 241, 0.08);
}

.login-brand {
  margin: 0;
  line-height: normal;
  font-size: inherit;
  color: inherit;
  display: flex;
  flex-direction: column;
  justify-content: flex-start;
  align-self: stretch;
  min-height: 100%;
  height: 100%;
  padding: 36px 32px;
  border-radius: 16px 0 0 16px;
  background:
    radial-gradient(ellipse 90% 70% at 20% 0%, rgba(99, 102, 241, 0.14) 0%, transparent 58%),
    radial-gradient(ellipse 60% 50% at 100% 100%, rgba(129, 140, 248, 0.08) 0%, transparent 55%),
    linear-gradient(165deg, #2d3550 0%, #384261 100%);
  position: relative;
  box-sizing: border-box;

  &::after {
    content: "";
    position: absolute;
    top: 0;
    right: 0;
    width: 1px;
    height: 100%;
    background: linear-gradient(180deg, transparent, rgba(165, 180, 252, 0.35), transparent);
  }
}

.brand-logo {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  margin-bottom: 14px;
  border-radius: 11px;
  background: $accent;
  box-shadow: 0 4px 16px rgba(99, 102, 241, 0.35);
}

.logo-icon {
  font-size: 22px;
  color: #fff;
}

.logo-img {
  width: 30px;
  height: 30px;
  object-fit: contain;
  border-radius: 7px;
  background: rgba(255, 255, 255, 0.94);
  padding: 2px;
  box-sizing: border-box;
}

.brand-title {
  margin: 0 0 8px;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: #f8fafc;
}

.brand-slogan {
  margin: 0 0 22px;
  font-size: 13px;
  color: #94a3b8;
  line-height: 1.5;
}

.feature-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.feature-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 0;
  border-top: 1px solid rgba(255, 255, 255, 0.08);

  &:first-child {
    border-top: none;
    padding-top: 0;
  }
}

.feature-num {
  flex-shrink: 0;
  font-family: "SF Mono", "Menlo", "Consolas", monospace;
  font-size: 11px;
  font-weight: 600;
  color: $accent-soft;
  letter-spacing: 0.06em;
  margin-top: 3px;
}

.feature-title {
  margin: 0 0 2px;
  font-size: 14px;
  font-weight: 600;
  color: #e2e8f0;
}

.feature-desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  color: #94a3b8;
}

.login-panel {
  min-width: 0;
  min-height: 100%;
  padding: 36px 32px;
  background: #fafbfc;
  box-sizing: border-box;
}

.panel-header {
  margin-bottom: 20px;
}

.panel-heading {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 700;
  color: $text;
  letter-spacing: -0.02em;
}

.panel-subheading {
  margin: 0;
  font-size: 13px;
  color: $text-muted;
}

.field-label {
  display: block;
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 500;
  color: #475569;
}

.captcha-row {
  display: flex;
  gap: 10px;
  align-items: center;

  ::v-deep .el-input {
    flex: 1;
  }
}

/* ── 表单 ── */
.login-form {
  ::v-deep .el-form-item {
    margin-bottom: 16px;
  }

  ::v-deep .el-form-item__content {
    line-height: normal;
  }

  ::v-deep .el-input {
    height: 44px;
    input {
      height: 44px;
      border-radius: 10px;
      color: $text;
      background: #fff;
      border: 1px solid #e2e8f0;
      font-size: 14px;
      transition: border-color 0.2s, box-shadow 0.2s, background 0.2s;
      &::placeholder {
        color: #a1a1aa;
      }
    }
    &.is-focus input,
    input:focus {
      background: #fff;
      border-color: $accent;
      box-shadow: 0 0 0 3px $accent-dim;
    }
  }

  .input-icon {
    height: 44px;
    width: 16px;
    margin-left: 2px;
    color: #a1a1aa;
  }
}

.captcha-item {
  ::v-deep .el-form-item__content {
    display: block;
  }
}

.login-code {
  flex-shrink: 0;
  width: 108px;
  height: 44px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid #e2e8f0;
  background: #fff;
  cursor: pointer;
  transition: border-color 0.2s;

  &:hover {
    border-color: rgba(99, 102, 241, 0.35);
  }

  img {
    width: 100%;
    height: 100%;
    object-fit: contain;
  }
}

@keyframes dotBlink {
  0%, 100% { opacity: 0.7; }
  50% { opacity: 1; }
}

.login-form-footer {
  margin-bottom: 4px;
}

.login-remember {
  ::v-deep .el-checkbox__label {
    color: $text-muted;
    font-size: 13px;
  }
  ::v-deep .el-checkbox__inner {
    background: #fff;
    border-color: #d4d4d8;
  }
  ::v-deep .el-checkbox__input.is-checked .el-checkbox__inner {
    background: $accent;
    border-color: $accent;
  }
}

.submit-item {
  margin-bottom: 0 !important;
  margin-top: 8px;
}

.login-btn {
  width: 100%;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: #fff !important;
  border-radius: 10px;
  border: none;
  background: $accent !important;
  box-shadow: 0 2px 8px rgba(99, 102, 241, 0.3);
  transition: background 0.2s, transform 0.15s, box-shadow 0.2s;

  &:hover:not(.is-loading) {
    background: $accent-hover !important;
    transform: translateY(-1px);
    box-shadow: 0 4px 16px rgba(99, 102, 241, 0.35);
  }
  &:active:not(.is-loading) {
    transform: translateY(0);
  }
}

.login-register {
  text-align: center;
  margin-top: 14px;
  .link-type {
    font-size: 13px;
    color: $accent;
    text-decoration: none;
    &:hover { text-decoration: underline; }
  }
}

@media (prefers-reduced-motion: reduce) {
  .login-bg-aurora,
  .login-bg-perspective,
  .login-bg-circuit,
  .login-bg-circuit-flow,
  .login-bg-beams,
  .login-bg-particles,
  .login-bg-flow,
  .login-bg-scanline,
  .login-bg-orb,
  .decor-corner,
  .decor-dot-green {
    animation: none;
  }
}

@media (max-width: 900px) and (min-width: 769px) {
  .login-unified {
    grid-template-columns: 260px minmax(0, 1fr);
  }

  .login-brand,
  .login-panel {
    padding: 32px 24px;
  }
}

@media (max-width: 768px) {
  .login {
    align-items: center;
    justify-content: center;
    overflow-x: hidden;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
    padding:
      max(16px, env(safe-area-inset-top))
      max(12px, env(safe-area-inset-right))
      max(16px, env(safe-area-inset-bottom))
      max(12px, env(safe-area-inset-left));
  }

  .login-bg-perspective,
  .login-bg-flow,
  .login-bg-particles,
  .login-bg-scanline {
    display: none;
  }

  .login-bg-orb-1 {
    width: 320px;
    height: 320px;
    margin-left: -160px;
  }

  .login-bg-orb-2,
  .login-bg-orb-3 {
    width: 220px;
    height: 220px;
  }

  .login-stage {
    max-width: none;
    width: 100%;
    padding: 0;
    margin: auto;
    flex-shrink: 0;
  }

  .login-brand {
    display: none;
  }

  .login-unified {
    grid-template-columns: 1fr;
    border-radius: 14px;
  }

  .login-panel {
    min-height: 0;
    padding: 28px 24px 24px;
    border-radius: 14px;
  }

  .login-form {
    ::v-deep .el-input input {
      font-size: 16px;
    }
  }

  .decor-corner,
  .decor-footer {
    display: none;
  }
}

@media (max-width: 480px) {
  .login-panel {
    padding: 24px 20px 20px;
  }

  .panel-heading {
    font-size: 18px;
  }

  .panel-header {
    margin-bottom: 16px;
  }

  .login-form {
    ::v-deep .el-form-item {
      margin-bottom: 14px;
    }
  }

  .captcha-row {
    gap: 8px;
  }

  .login-code {
    width: 96px;
  }
}

@media (max-width: 360px) {
  .captcha-row {
    flex-direction: column;
    align-items: stretch;
  }

  .login-code {
    width: 100%;
  }
}
</style>
