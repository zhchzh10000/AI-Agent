<template>
  <el-breadcrumb class="app-breadcrumb" separator="/">
    <transition-group name="breadcrumb">
      <!-- 添加返回按钮，仅在二级菜单时显示 -->
      <el-breadcrumb-item v-if="isSecondLevelMenu" :key="'back'">
        <a @click.prevent="goBack" class="back-btn">
          <i class="el-icon-back"></i> 返回
        </a>
      </el-breadcrumb-item>
      
      <el-breadcrumb-item v-for="(item, index) in levelList" :key="item.path">
        <span v-if="item.redirect === 'noRedirect' || index == levelList.length - 1" class="no-redirect">{{ item.meta.title }}</span>
        <a v-else @click.prevent="handleLink(item)">{{ item.meta.title }}</a>
      </el-breadcrumb-item>
    </transition-group>
  </el-breadcrumb>
</template>

<script>
import { partnerSettingsNavQuery } from '@/utils/partnerSettingsRoute'
import { backToAgentChatFromSkills, isAgentChatSkillPanelRoute } from '@/utils/skillsPanelRoute'

export default {
  data() {
    return {
      levelList: null,
      isSecondLevelMenu: false  // 标识是否为二级菜单
    }
  },
  watch: {
    $route(route) {
      // if you go to the redirect page, do not update the breadcrumbs
      if (route.path.startsWith('/redirect/')) {
        return
      }
      this.getBreadcrumb()
    }
  },
  created() {
    this.getBreadcrumb()
  },
  methods: {
    getBreadcrumb() {
      // only show routes with meta.title
      let matched = []
      const router = this.$route
      const pathNum = this.findPathNum(router.path)
      
      // multi-level menu
      if (pathNum > 2) {
        const reg = /\/\w+/gi
        const pathList = router.path.match(reg).map((item, index) => {
          if (index !== 0) item = item.slice(1)
          return item
        })
        this.getMatched(pathList, this.$store.getters.defaultRoutes, matched)
      } else {
        matched = router.matched.filter(item => item.meta && item.meta.title)
      }
      
      this.levelList = matched.filter(item => item.meta && item.meta.title && item.meta.breadcrumb !== false)
      
      // 检测是否为二级菜单（当前路径层级为2级，且不是根路径）
      this.isSecondLevelMenu = pathNum === 2 && router.path !== '/' && router.path.split('/').filter(Boolean).length === 2
    },
    findPathNum(str, char = "/") {
      let index = str.indexOf(char)
      let num = 0
      while (index !== -1) {
        num++
        index = str.indexOf(char, index + 1)
      }
      return num
    },
    getMatched(pathList, routeList, matched) {
      let data = routeList.find(item => item.path == pathList[0] || (item.name += '').toLowerCase() == pathList[0])
      if (data) {
        matched.push(data)
        if (data.children && pathList.length) {
          pathList.shift()
          this.getMatched(pathList, data.children, matched)
        }
      }
    },
    isDashboard(route) {
      const name = route && route.name
      if (!name) {
        return false
      }
      return name.trim() === 'Index'
    },
    handleLink(item) {
      const { redirect, path } = item
      if (redirect) {
        this.$router.push(redirect)
        return
      }
      this.$router.push(path)
    },
    goBack() {
      const path = this.$route.path || ''
      if (path === '/agentChat/skills' || path.startsWith('/agentChat/skills/')) {
        const query = { ...this.$route.query }
        delete query.section
        delete query.tab
        this.$router.push({ path: '/agentChat', query })
        return
      }
      if (path === '/partner/settings' || path.startsWith('/partner/settings/')) {
        const from = this.$route.query.from
        if (from) {
          this.$router.push(decodeURIComponent(from))
          return
        }
        if (path === '/partner/settings') {
          this.$router.push('/partner')
          return
        }
        this.$router.push({
          path: '/partner/settings',
          query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
        })
        return
      }
      this.$router.go(-1)
    },

  }
}
</script>

<style lang="scss" scoped>
.app-breadcrumb.el-breadcrumb {
  display: inline-block;
  font-size: 14px;
  line-height: 50px;
  .no-redirect {
    color: #97a8be;
    cursor: text;
  }
  .back-btn {
    color: #97a8be;
    cursor: pointer;
  }
}
</style>
