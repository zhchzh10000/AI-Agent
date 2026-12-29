<template>
  <div class="ps-main-body ps-main-body--fill">
    <SkillsSection :standalone-public="isStandalone" />
  </div>
</template>

<script>
import SkillsSection from './SkillsSection.vue'

export default {
  name: 'PartnerSettingsSkillsPage',
  components: { SkillsSection },
  computed: {
    isStandalone() {
      return this.$route.path === '/skill-market'
    }
  }
}
</script>
