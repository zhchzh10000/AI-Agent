<template>
  <div class="app-container site-setting">
    <el-form ref="form" :model="form" label-width="100px" class="site-form">
      <el-form-item label="站点名称">
        <el-input
          v-model="form.name"
          placeholder="请输入站点名称"
          maxlength="50"
          show-word-limit
          clearable
        />
        <div class="site-tip">显示在登录页与左侧导航栏；留空则使用默认名称 {{ defaultName }}。</div>
      </el-form-item>

      <el-form-item label="站点 Logo">
        <image-upload
          v-model="form.logo"
          :limit="1"
          :file-size="2"
          :file-type="['png', 'jpg', 'jpeg']"
        />
        <div class="site-tip">支持 PNG/JPG，建议正方形、透明背景，大小不超过 2MB；留空则使用默认图标。</div>
      </el-form-item>

      <el-form-item label="效果预览">
        <div class="site-preview">
          <span class="site-preview-badge">
            <img v-if="previewLogo" :src="previewLogo" class="site-preview-img" alt="">
            <svg-icon v-else icon-class="智能体" class="site-preview-icon" />
          </span>
          <span class="site-preview-name">{{ form.name || defaultName }}</span>
        </div>
      </el-form-item>

      <el-form-item>
        <el-button type="primary" :loading="saving" @click="handleSave">保 存</el-button>
        <el-button :disabled="saving" @click="handleResetDefault">恢复默认</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script>
import { getSiteInfo, updateSiteInfo } from '@/api/system/site'
import { resolveResourceUrl } from '@/utils/resourceUrl'
import { useDynamicTitle } from '@/utils/dynamicTitle'

export default {
  name: 'SiteSetting',
  data() {
    return {
      defaultName: process.env.VUE_APP_TITLE || 'AI-Agent',
      form: {
        name: '',
        logo: ''
      },
      saving: false
    }
  },
  computed: {
    previewLogo() {
      return this.form.logo ? resolveResourceUrl(this.form.logo) : ''
    }
  },
  created() {
    this.loadSiteInfo()
  },
  methods: {
    loadSiteInfo() {
      getSiteInfo({ headers: { skipErrorHandler: true } }).then(res => {
        const data = (res && res.data) || {}
        this.form.name = data.name || ''
        this.form.logo = data.logo || ''
      })
    },
    handleSave() {
      if (this.saving) return
      this.saving = true
      updateSiteInfo({ name: this.form.name, logo: this.form.logo }).then(res => {
        this.applyResult(res)
        this.$modal.msgSuccess('保存成功')
      }).catch(() => {
        // 错误提示由请求拦截器统一处理
      }).finally(() => {
        this.saving = false
      })
    },
    handleResetDefault() {
      this.$confirm('确定恢复默认站点名称和 Logo 吗？', '恢复默认', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.saving = true
        return updateSiteInfo({ name: '', logo: '' }).then(res => {
          this.applyResult(res)
          this.$modal.msgSuccess('已恢复默认')
        })
      }).catch(() => {}).finally(() => {
        this.saving = false
      })
    },
    applyResult(res) {
      const data = (res && res.data) || {}
      this.form.name = data.name || ''
      this.form.logo = data.logo || ''
      this.$store.dispatch('site/applySiteInfo', { name: this.form.name, logo: this.form.logo })
      useDynamicTitle()
    }
  }
}
</script>

<style scoped lang="scss">
.site-setting {
  .site-form {
    max-width: 620px;
  }

  .site-tip {
    margin-top: 6px;
    font-size: 12px;
    line-height: 1.5;
    color: #909399;
  }

  .site-preview {
    display: flex;
    align-items: center;
    gap: 10px;
    height: 42px;
    padding: 0 14px;
    border: 1px dashed #dcdfe6;
    border-radius: 8px;
    background: #fafbfc;
  }

  .site-preview-badge {
    width: 28px;
    height: 28px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    border-radius: 8px;
    background: linear-gradient(145deg, rgba(83, 170, 255, 0.24), rgba(43, 204, 255, 0.16)), #f4f9ff;
    border: 1px solid rgba(78, 161, 255, 0.48);
    overflow: hidden;
  }

  .site-preview-img {
    width: 22px;
    height: 22px;
    object-fit: contain;
  }

  .site-preview-icon {
    font-size: 18px;
    color: hsl(210, 100%, 55%) !important;
  }

  .site-preview-name {
    font-size: 15px;
    font-weight: 600;
    color: #0f1f45;
  }
}
</style>
