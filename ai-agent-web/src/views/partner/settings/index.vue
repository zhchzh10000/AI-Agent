<template>
  <div
    class="partner-settings-fill skill-use-fill skill-center"
    :class="{ 'is-standalone': isStandalone }"
    :style="fillStyle"
  >
    <div class="partner-settings-shell">
      <main class="ps-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script>
import { parsePartnerSettingsFromQuery } from '@/utils/partnerSettingsRoute'
import { agentChatSkillsNav } from '@/utils/skillsPanelRoute'

export default {
  name: 'PartnerSettings',
  computed: {
    isStandalone() {
      return this.$route.path === '/skill-market'
    },
    fillStyle() {
      if (this.isStandalone) {
        return { boxSizing: 'border-box' }
      }
      const footerReserve = this.$store.state.settings.footerVisible ? 36 : 0
      return {
        padding: `8px 8px ${8 + footerReserve}px 8px`,
        boxSizing: 'border-box'
      }
    }
  },
  mounted() {
    this.redirectAgentChatFromSettings()
  },
  methods: {
    /** 旧链接 /partner/settings?from=/agentChat... → 智能体聊天内嵌技能面板 */
    redirectAgentChatFromSettings() {
      if (this.isStandalone) return
      const parsed = parsePartnerSettingsFromQuery(this.$route.query && this.$route.query.from)
      if (!parsed || parsed.path !== '/agentChat') return
      const query = {
        ...parsed.query,
        section: this.$route.query.section || 'skills',
        tab: this.$route.query.tab || 'mine'
      }
      this.$router.replace(agentChatSkillsNav({ path: '/agentChat', query }, 'skills')).catch(() => {})
    }
  }
}
</script>

<style lang="scss" scoped>
.partner-settings-fill {
  flex: 1 1 0%;
  min-height: 0;
  min-width: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f0f2f5;
  box-sizing: border-box;

  &.is-standalone {
    height: 100vh;
    min-height: 100vh;
  }
}

.partner-settings-shell {
  flex: 1 1 0%;
  min-height: 0;
  height: 100%;
  display: flex;
  align-items: stretch;
  background: #fff;
  border-radius: 12px;
  border: 1px solid rgba(226, 232, 240, 0.9);
  box-shadow:
    0 4px 6px -1px rgba(15, 23, 42, 0.06),
    0 12px 28px -8px rgba(15, 23, 42, 0.1);
  overflow: hidden;
}

.ps-main {
  flex: 1 1 0%;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

@media screen and (max-width: 768px) {
  .partner-settings-fill {
    height: 100%;
    min-height: 100%;
    padding: 0 !important;
  }

  .partner-settings-shell {
    border-radius: 0;
    border-left: none;
    border-right: none;
    box-shadow: none;
  }
}
</style>

<style lang="scss">
.partner-settings-fill .ps-main-body {
  flex: 1 1 0%;
  min-height: 0;
  overflow: auto;
  padding: 16px 20px 20px;

  &--fill {
    overflow: hidden;
    display: flex;
    flex-direction: column;
    padding-bottom: 20px;
  }
}

@media screen and (max-width: 768px) {
  .partner-settings-fill .ps-main-body {
    padding: 16px;

    &--fill {
      padding-bottom: 16px;
    }
  }
}
</style>
