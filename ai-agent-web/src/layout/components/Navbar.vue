<template>
  <div class="navbar" :class="'nav' + navType">
    <hamburger id="hamburger-container" :is-active="sidebar.opened" class="hamburger-container" @toggleClick="toggleSideBar" />
    
    <!-- 聊天页 / 打分统计页：返回智能体管理 -->
    <el-button
      v-if="showBackToAgentManagement"
      type="text"
      icon="el-icon-back"
      @click="goBackToAgentList"
      class="chat-back-btn"
    >
      返回
    </el-button>
    <template v-else-if="showBackToSkillCenter">
      <el-button
        type="text"
        icon="el-icon-back"
        @click="goSkillCenter"
        class="chat-back-btn"
      >
        返回
      </el-button>
      <span v-if="skillSubNavTitle" class="skill-center-nav-title">{{ skillSubNavTitle }}</span>
    </template>

    <breadcrumb
      v-if="navType == 1 && !showInlineBackNav"
      id="breadcrumb-container"
      class="breadcrumb-container"
    />
    <top-nav v-if="navType == 2" id="topmenu-container" class="topmenu-container" />
    <template v-if="navType == 3">
      <logo v-show="showLogo" :collapse="false"></logo>
      <top-bar id="topbar-container" class="topbar-container" />
    </template>
    <div class="right-menu">
      <!-- <template v-if="device!=='mobile'">
        <search id="header-search" class="right-menu-item" />

        <el-tooltip content="源码地址" effect="dark" placement="bottom">
          <ruo-yi-git id="ruoyi-git" class="right-menu-item hover-effect" />
        </el-tooltip>

        <el-tooltip content="文档地址" effect="dark" placement="bottom">
          <ruo-yi-doc id="ruoyi-doc" class="right-menu-item hover-effect" />
        </el-tooltip>

        <screenfull id="screenfull" class="right-menu-item hover-effect" />

        <el-tooltip content="布局大小" effect="dark" placement="bottom">
          <size-select id="size-select" class="right-menu-item hover-effect" />
        </el-tooltip>

      </template> -->

      <el-dropdown class="avatar-container right-menu-item hover-effect" trigger="hover">
        <div class="avatar-wrapper">
          <img :src="avatar" class="user-avatar">
          <span class="user-nickname"> {{ nickName }} </span>
        </div>
        <el-dropdown-menu slot="dropdown">
          <router-link to="/user/profile">
            <el-dropdown-item>个人中心</el-dropdown-item>
          </router-link>
          <el-dropdown-item @click.native="setLayout" v-if="setting">
            <span>布局设置</span>
          </el-dropdown-item>
          <el-dropdown-item divided @click.native="logout">
            <span>退出登录</span>
          </el-dropdown-item>
        </el-dropdown-menu>
      </el-dropdown>
    </div>
  </div>
</template>

<script>
import { mapGetters } from 'vuex'
import Breadcrumb from '@/components/Breadcrumb'
import TopNav from '@/components/TopNav'
import TopBar from './TopBar'
import Logo from './Sidebar/Logo'
import Hamburger from '@/components/Hamburger'
import Screenfull from '@/components/Screenfull'
import SizeSelect from '@/components/SizeSelect'
import Search from '@/components/HeaderSearch'
import RuoYiGit from '@/components/RuoYi/Git'
import RuoYiDoc from '@/components/RuoYi/Doc'
import { setPublicChatSessionOnly } from '@/utils/publicChatSession'
import { partnerSettingsNavQuery } from '@/utils/partnerSettingsRoute'
import { backToAgentChatFromSkills, isAgentChatSkillPanelRoute } from '@/utils/skillsPanelRoute'

export default {
  emits: ['setLayout'],
  components: {
    Breadcrumb,
    Logo,
    TopNav,
    TopBar,
    Hamburger,
    Screenfull,
    SizeSelect,
    Search,
    RuoYiGit,
    RuoYiDoc
  },
  computed: {
    ...mapGetters([
      'sidebar',
      'avatar',
      'device',
      'nickName'
    ]),
    setting: {
      get() {
        return this.$store.state.settings.showSettings
      }
    },
    navType: {
      get() {
        return this.$store.state.settings.navType
      }
    },
    showLogo: {
      get() {
        return this.$store.state.settings.sidebarLogo
      }
    },
    isChatPage() {
      return this.$route.path === '/agentChat' || this.$route.path.startsWith('/agentChat')
    },
    /** 智能体打分统计独立页 */
    isAgentScoreStatsPage() {
      return this.$route.name === 'agentScoreStats'
    },
    showBackToAgentManagement() {
      return this.isChatPage || this.isAgentScoreStatsPage
    },
    /** 顶栏已用「返回 + 标题」替代时，不再显示面包屑以免重复 */
    showInlineBackNav() {
      return this.showBackToAgentManagement || this.showBackToSkillCenter
    },
    showBackToSkillCenter() {
      const p = this.$route.path
      if (!p) return false
      if (p === '/agentChat' && isAgentChatSkillPanelRoute(this.$route)) return true
      if (p === '/partner/settings') return true
      if (p === '/partner/settings/create') return true
      if (p.startsWith('/partner/settings/detail/')) return true
      if (p.startsWith('/partner/use/')) return true
      if (!p.startsWith('/skillCenter/')) return false
      if (p === '/skillCenter/create') return true
      if (p.startsWith('/skillCenter/detail/')) return true
      if (p.startsWith('/skillCenter/use/')) return true
      return false
    },
    skillSubNavTitle() {
      if (!this.showBackToSkillCenter) return ''
      if (isAgentChatSkillPanelRoute(this.$route)) {
        const panel = String(this.$route.query.panel || '')
        if (panel === 'skills-create') return '新建技能'
        if (panel === 'skills-detail') return '技能详情'
        return '技能管理'
      }
      return (this.$route.meta && this.$route.meta.title) || ''
    }
  },
  methods: {
    toggleSideBar() {
      this.$store.dispatch('app/toggleSideBar')
    },
    setLayout(event) {
      this.$emit('setLayout')
    },
    logout() {
      this.$confirm('确定注销并退出系统吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        setPublicChatSessionOnly(false)
        this.$store.dispatch('LogOut').then(() => {
          location.href = '/login'
        })
      }).catch(() => {})
    },
    goBackToAgentList() {
      this.$router.push('/agentManagement')
    },
    goSkillCenter() {
      const p = this.$route.path
      if (p === '/agentChat' && isAgentChatSkillPanelRoute(this.$route)) {
        this.$router.replace(backToAgentChatFromSkills(this.$route))
        return
      }
      if (p === '/partner/settings') {
        this.goPartnerSettingsBack()
        return
      }
      if (p.startsWith('/partner/use/')) {
        const id = this.$route.params.id
        if (id) {
          this.$router.push('/partner/settings/detail/' + id)
        } else {
          this.$router.push({
            path: '/partner/settings',
            query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
          })
        }
        return
      }
      if (
        p === '/partner/settings/create' ||
        p.startsWith('/partner/settings/detail/') ||
        this.$route.query.from === 'partner'
      ) {
        this.$router.push({
          path: '/partner/settings',
          query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
        })
        return
      }
      if (p.startsWith('/skillCenter/use/')) {
        const id = this.$route.params.id
        if (id) {
          this.$router.push('/skillCenter/detail/' + id)
        } else {
          this.$router.push('/skillCenter')
        }
        return
      }
      this.$router.push('/skillCenter')
    },
    /** 技能管理列表：优先回到来源页（如智能体聊天），否则回到智能伙伴 */
    goPartnerSettingsBack() {
      const from = this.$route.query.from
      if (from) {
        this.$router.push(decodeURIComponent(from))
        return
      }
      this.$router.push('/partner')
    }
  }
}
</script>

<style lang="scss" scoped>
.navbar.nav3 {
  .hamburger-container {
    display: none !important;
  }
}

.navbar {
  height: 50px;
  overflow: hidden;
  position: relative;
  background: #fff;
  box-shadow: 0 1px 4px rgba(0,21,41,.08);
  display: flex;
  align-items: center;
  // padding: 0 8px;
  box-sizing: border-box;

  .hamburger-container {
    line-height: 46px;
    height: 100%;
    cursor: pointer;
    transition: background .3s;
    -webkit-tap-highlight-color:transparent;
    display: flex;
    align-items: center;
    flex-shrink: 0;
    margin-right: 8px;

    &:hover {
      background: rgba(0, 0, 0, .025)
    }
  }

  .chat-back-btn {
    margin-right: 12px;
    padding: 0 12px;
    height: 100%;
    display: flex;
    align-items: center;
    color: #606266;
    font-size: 14px;
    
    &:hover {
      color: #1990ff;
    }
  }

  .skill-center-nav-title {
    font-size: 15px;
    font-weight: 600;
    color: #303133;
    max-width: 40vw;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .breadcrumb-container {
    flex-shrink: 0;
  }

  .topmenu-container {
    position: absolute;
    left: 50px;
  }

  .topbar-container {
    flex: 1;
    min-width: 0;
    display: flex;
    align-items: center;
    overflow: hidden;
    margin-left: 8px;
  }

  .errLog-container {
    display: inline-block;
    vertical-align: top;
  }

  .right-menu {
    height: 100%;
    line-height: 50px;
    display: flex;
    align-items: center;
    margin-left: auto;

    &:focus {
      outline: none;
    }

    .right-menu-item {
      display: inline-block;
      padding: 0 8px;
      height: 100%;
      font-size: 18px;
      color: #5a5e66;
      vertical-align: text-bottom;

      &.hover-effect {
        cursor: pointer;
        transition: background .3s;

        &:hover {
          background: rgba(0, 0, 0, .025)
        }
      }
    }

    .avatar-container {
      margin-right: 0px;
      padding-right: 0px;

      .avatar-wrapper {
        margin-top: 10px;
        right: 8px;
        position: relative;

        .user-avatar {
          cursor: pointer;
          width: 30px;
          height: 30px;
          border-radius: 50%;
        }

        .user-nickname{
          position: relative;
          bottom: 10px;
          left: 2px;
          font-size: 14px;
          font-weight: bold;
        }

        .el-icon-caret-bottom {
          cursor: pointer;
          position: absolute;
          right: -20px;
          top: 25px;
          font-size: 12px;
        }
      }
    }
  }
}
</style>
