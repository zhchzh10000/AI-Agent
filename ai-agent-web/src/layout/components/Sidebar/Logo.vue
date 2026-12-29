<template>
  <div class="sidebar-logo-container" :class="{'collapse':collapse}">
    <transition name="sidebarLogoFade">
      <router-link v-if="collapse" key="collapse" class="sidebar-logo-link" to="/">
        <span class="logo-badge">
          <img v-if="siteLogo" :src="siteLogo" class="sidebar-logo-img" alt="">
          <svg-icon v-else icon-class="智能体" class="sidebar-logo-icon" />
        </span>
      </router-link>
      <router-link v-else key="expand" class="sidebar-logo-link" to="/">
        <span class="logo-badge">
          <img v-if="siteLogo" :src="siteLogo" class="sidebar-logo-img" alt="">
          <svg-icon v-else icon-class="智能体" class="sidebar-logo-icon" />
        </span>
        <span class="sidebar-title">{{ siteName }}</span>
      </router-link>
    </transition>
  </div>
</template>

<script>
import { resolveResourceUrl } from '@/utils/resourceUrl'

export default {
  name: 'SidebarLogo',
  props: {
    collapse: {
      type: Boolean,
      required: true
    }
  },
  computed: {
    /** 站点名称：系统管理 → 站点外观可配置，未配置时回退编译期默认值 */
    siteName() {
      return (this.$store.state.site && this.$store.state.site.name) || process.env.VUE_APP_TITLE || 'AI-Agent'
    },
    /** 站点 Logo：上传后使用相对路径拼接 API 基础路径，未上传时使用默认图标 */
    siteLogo() {
      const logo = this.$store.state.site && this.$store.state.site.logo
      return logo ? resolveResourceUrl(logo) : ''
    }
  }
}
</script>

<style lang="scss" scoped>
.sidebarLogoFade-enter-active {
  transition: opacity 1.5s;
}

.sidebarLogoFade-enter,
.sidebarLogoFade-leave-to {
  opacity: 0;
}

.sidebar-logo-container {
  position: relative;
  height: 52px;
  padding: 0 16px;
  background: linear-gradient(120deg, #f7fbff 0%, #ffffff 38%, #f2f9ff 72%, #ffffff 100%);
  background-size: 220% 220%;
  border-bottom: 1px solid rgba(24, 144, 255, 0.12);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  animation: logoBgShift 10s ease infinite;

  .sidebar-logo-link {
    height: 42px;
    display: flex;
    align-items: center;
    justify-content: center;
    text-decoration: none;
    gap: 10px;
    padding: 0 10px;
    box-sizing: border-box;
    position: relative;
    border-radius: 8px;
    transition: box-shadow 0.25s ease, background-color 0.25s ease;
  }

  .sidebar-logo-link.router-link-active,
  .sidebar-logo-link:hover {
    background: linear-gradient(135deg, rgba(96, 176, 255, 0.08), rgba(255, 255, 255, 0.66));
  }

  .logo-badge {
    width: 32px;
    height: 32px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    border-radius: 10px;
    background: linear-gradient(145deg, rgba(83, 170, 255, 0.24), rgba(43, 204, 255, 0.16)), #f4f9ff;
    border: 1px solid rgba(78, 161, 255, 0.48);
    flex-shrink: 0;
    position: relative;
    overflow: hidden;
  }

  .sidebar-logo-link.router-link-active .logo-badge,
  .sidebar-logo-link:hover .logo-badge {
    animation: badgePulse 2.4s ease-in-out infinite;
  }

  .logo-badge::after {
    content: '';
    position: absolute;
    inset: 0;
    border-radius: 10px;
    pointer-events: none;
    border: 1px solid rgba(100, 186, 255, 0.48);
    opacity: 0.8;
  }

  .logo-badge::before {
    content: '';
    position: absolute;
    left: -120%;
    top: 0;
    width: 80%;
    height: 100%;
    transform: skewX(-18deg);
    background: linear-gradient(90deg, rgba(255, 255, 255, 0), rgba(173, 235, 255, 0.62), rgba(255, 255, 255, 0));
    animation: badgeSweep 3.6s ease-in-out infinite;
  }

  .sidebar-logo-icon {
    font-size: 20px;
    /* 使用 hsl 避免 ThemePicker 替换，始终为蓝色 #1890ff */
    color: hsl(210, 100%, 55%) !important;
    flex-shrink: 0;
    display: block;
    line-height: 1;
    transform: translate(0.5px, 0.4px);
    position: relative;
    z-index: 1;
  }

  .sidebar-logo-img {
    width: 24px;
    height: 24px;
    object-fit: contain;
    border-radius: 6px;
    flex-shrink: 0;
    display: block;
    position: relative;
    z-index: 1;
  }

  .sidebar-title {
    font-weight: 600;
    font-size: 15px;
    color: #0f1f45;
    font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Avenir, Helvetica Neue, Arial, sans-serif;
    letter-spacing: 0.01em;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    position: relative;
    margin-left: 3px;
  }

  &.collapse {
    .sidebar-logo-link {
      width: 42px;
      padding: 0;
    }
    .logo-badge {
      width: 30px;
      height: 30px;
      border-radius: 9px;
    }
    .sidebar-logo-icon {
      font-size: 19px;
    }
    .sidebar-logo-img {
      width: 22px;
      height: 22px;
    }
  }
}

@keyframes logoBgShift {
  0%, 100% { background-position: 0% 50%; }
  50% { background-position: 100% 50%; }
}

@keyframes badgePulse {
  0%, 100% {
    border-color: rgba(78, 161, 255, 0.48);
  }
  50% {
    border-color: rgba(58, 176, 255, 0.72);
  }
}

@keyframes badgeSweep {
  0%, 22% { left: -120%; opacity: 0; }
  32% { opacity: 1; }
  58% { left: 140%; opacity: 0.95; }
  100% { left: 140%; opacity: 0; }
}

</style>
