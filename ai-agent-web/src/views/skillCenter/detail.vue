<template>
  <div :class="isSkillPanelEmbedded ? 'ps-main-body ps-main-body--fill' : null">
  <div
    class="app-container skill-detail"
    v-loading="loading"
    :class="{
      'skill-detail--workbench': detail.id && !isToolSkill,
      'skill-detail--tool': detail.id && isToolSkill,
      'skill-detail--info-editing': detail.id && isEditingInfo,
      'skill-detail--embedded': isSkillPanelEmbedded
    }"
  >
    <div v-if="isAgentChatSkillPanel" class="skill-panel-back-row">
      <button type="button" class="skill-panel-back-btn" @click="goBack">
        <i class="el-icon-arrow-left" />
        <span>返回技能列表</span>
      </button>
    </div>
    <template v-if="detail.id">
      <!-- 工具型 · 可编辑：直接进入与创建页一致的基本信息表单 -->
      <div v-if="showToolEditForm" class="tool-detail-edit">
        <el-form
          ref="infoForm"
          :model="metaForm"
          :rules="infoRules"
          label-position="top"
          size="small"
          class="create-form-figma tool-detail-edit__form"
        >
          <section class="create-form-block">
            <div class="create-form-block__head">
              <h3 class="create-form-block__title">工具信息</h3>
              <span class="create-form-block__meta">@{{ detail.createBy || '—' }}</span>
            </div>
            <div class="create-form-block__row">
              <el-form-item label="展示名称" prop="displayName" class="create-form-block__col">
                <el-input v-model="metaForm.displayName" placeholder="例如：API工作流" />
              </el-form-item>
              <el-form-item label="工具目录名" prop="name" class="create-form-block__col">
                <el-input v-model="metaForm.name" class="input-skill-name" disabled />
              </el-form-item>
            </div>
            <el-form-item label="工具描述" prop="description">
              <el-input
                v-model="metaForm.description"
                type="textarea"
                :rows="3"
                resize="none"
                placeholder="简要说明用途与能力边界"
              />
            </el-form-item>
          </section>
          <section class="create-form-block">
            <h3 class="create-form-block__title">能力与分类</h3>
            <el-form-item label="绑定模型" prop="modelId">
              <el-select
                v-model="metaForm.modelId"
                :loading="modelLoading"
                placeholder="请选择流模型"
                style="width: 100%"
                popper-class="skill-model-select-popper"
              >
                <el-option
                  v-for="m in modelOptions"
                  :key="m.id"
                  :label="modelOptionLabel(m)"
                  :value="m.id"
                >
                  <div class="skill-model-option">
                    <span class="skill-model-option__title">{{ modelOptionLabel(m) }}</span>
                    <span v-if="modelOptionDesc(m)" class="skill-model-option__desc">{{ modelOptionDesc(m) }}</span>
                  </div>
                </el-option>
              </el-select>
              <p v-if="selectedModelDesc" class="skill-model-selected-desc">{{ selectedModelDesc }}</p>
            </el-form-item>
            <p style="margin: -6px 0 10px; color: #e6a23c; font-size: 12px">工具型技能已下线，绑定模型不再生效。</p>
            <el-form-item label="标签">
              <div class="skill-tag-editor">
                <el-tag
                  v-for="(tag, index) in editTagList"
                  :key="tag + '-' + index"
                  closable
                  size="small"
                  class="skill-tag-editor__tag"
                  @close="removeEditTag(index)"
                >{{ tag }}</el-tag>
                <el-input
                  v-if="tagInputVisible"
                  ref="tagInput"
                  v-model="tagInputValue"
                  size="small"
                  class="skill-tag-editor__input"
                  placeholder="输入后回车"
                  @keyup.enter.native="confirmTagInput"
                  @blur="confirmTagInput"
                />
                <el-button
                  v-else
                  class="skill-tag-editor__add"
                  size="small"
                  icon="el-icon-plus"
                  @click="showTagInput"
                >添加标签</el-button>
              </div>
            </el-form-item>
          </section>
          <section class="create-form-block create-form-block--last">
            <h3 class="create-form-block__title">展示设置</h3>
            <div class="create-form-extras">
              <div class="create-form-extras__icon">
                <span class="create-form-extras__label">图标</span>
                <div class="icon-uploader">
                  <image-upload
                    v-model="metaForm.iconUrl"
                    :limit="1"
                    :file-size="2"
                    :is-show-tip="false"
                    accept="image/png,image/jpeg,.png,.jpg,.jpeg"
                  />
                </div>
              </div>
              <div class="create-form-extras__public">
                <span class="create-form-extras__label">是否公开</span>
                <el-switch v-model="metaForm.isPublic" />
              </div>
            </div>
          </section>
        </el-form>
        <div class="tool-detail-edit__footer">
          <el-button
            v-if="showToolUseInChat"
            class="detail-footer-btn"
            type="primary"
            plain
            icon="el-icon-position"
            @click="goUseToolInChat"
          >在对话中使用</el-button>
          <el-button
            v-hasPermi="['know:skill:edit']"
            class="detail-footer-btn"
            type="primary"
            icon="el-icon-check"
            :loading="saving"
            @click="saveBasicInfoBand"
          >保存</el-button>
        </div>
      </div>

      <!-- 工具型 · 只读（他人公开工具等） -->
      <template v-else-if="showToolReadonlyPanel">
        <div class="detail-tool-readonly-head">
          <div class="detail-tool-readonly-head__icon">
            <img
              v-if="detailIconDisplayUrl && !detailIconBroken"
              :src="detailIconDisplayUrl"
              alt=""
              class="detail-info-icon-img"
              @error="onDetailIconError"
            >
            <div v-else class="detail-info-icon-fallback" aria-hidden="true">
              <i class="el-icon-cpu detail-info-icon-fallback__ico" />
            </div>
          </div>
          <div class="detail-tool-readonly-head__main">
            <h2 class="detail-display-name">{{ metaForm.displayName || detail.displayName || '—' }}</h2>
            <div class="detail-info-header__meta">
              <span class="detail-owner">@{{ detail.createBy || '—' }}</span>
              <span class="detail-type-badge detail-type-badge--tool">工具</span>
              <el-tag type="primary" size="small" effect="plain" class="detail-vis-tag">公开</el-tag>
            </div>
          </div>
        </div>
        <div class="detail-readonly-outer">
          <p class="hint public-readonly-hint detail-readonly-banner">
            此工具为公开，仅可查看；您为作者且为私有时可编辑基本信息。
          </p>
        </div>
        <div class="detail-tool-panel">
          <div class="detail-tool-usage">
            <div class="detail-tool-usage__icon" aria-hidden="true">
              <i class="el-icon-info" />
            </div>
            <div class="detail-tool-usage__body">
              <p class="detail-tool-usage__title">工具型技能已下线</p>
              <p class="detail-tool-usage__desc">
                工具型技能原通过“流模型”在智能体对话页的工具栏中调用，该能力已下线。已有工具仅保留查看与删除，无法在对话中使用。
              </p>
            </div>
          </div>
          <div class="detail-tool-config-card">
            <h3 class="detail-tool-config-card__title">工具配置</h3>
            <dl class="detail-tool-config-list">
              <div class="detail-tool-config-row">
                <dt>工具目录名</dt>
                <dd><code class="detail-tool-code">{{ detail.name || '—' }}</code></dd>
              </div>
              <div class="detail-tool-config-row">
                <dt>绑定模型</dt>
                <dd>{{ boundModelName || '—' }}</dd>
              </div>
              <div class="detail-tool-config-row">
                <dt>模型类型</dt>
                <dd>流模型</dd>
              </div>
            </dl>
          </div>
          <div class="detail-tool-footer">
            <el-button class="detail-footer-btn" @click="goBack">返回</el-button>
            <el-button
              v-if="showToolUseInChat"
              type="primary"
              class="detail-footer-btn"
              icon="el-icon-position"
              @click="goUseToolInChat"
            >在对话中使用</el-button>
          </div>
        </div>
      </template>

      <!-- 技能型：原有详情 + 工作区 -->
      <template v-else>
      <div class="detail-info-outer">
        <div class="detail-info-inner">
          <template v-if="!isEditingInfo">
            <div class="detail-info-view">
              <div class="detail-info-icon">
                <img
                  v-if="detailIconDisplayUrl && !detailIconBroken"
                  :key="detailIconDisplayUrl"
                  :src="detailIconDisplayUrl"
                  alt=""
                  class="detail-info-icon-img"
                  @error="onDetailIconError"
                >
                <div
                  v-else
                  class="detail-info-icon-fallback"
                  aria-hidden="true"
                  title="默认技能图标"
                >
                  <i class="el-icon-cpu detail-info-icon-fallback__ico" />
                </div>
              </div>
              <div class="detail-info-main">
                <div class="detail-info-header">
                  <div class="detail-info-header__row detail-info-header__row--title">
                    <div class="detail-info-header__title-block">
                      <h2 class="detail-display-name">{{ metaForm.displayName || detail.displayName || '—' }}</h2>
                      <div class="detail-info-header__meta">
                        <span class="detail-owner">@{{ detail.createBy || '—' }}</span>
                        <span
                          v-if="isToolSkill"
                          class="detail-type-badge detail-type-badge--tool"
                        >工具</span>
                        <el-tag
                          v-for="(t, i) in tagPills"
                          :key="'skill-tag-' + i"
                          type="info"
                          size="small"
                          effect="plain"
                          class="detail-vis-tag"
                        >{{ t }}</el-tag>
                        <el-tag
                          v-if="metaForm.isPublic"
                          type="primary"
                          size="small"
                          effect="plain"
                          class="detail-vis-tag"
                        >公开</el-tag>
                        <el-tag v-else type="info" size="small" effect="plain" class="detail-vis-tag">私有</el-tag>
                        <el-tag
                          v-if="!isToolSkill && detail.status !== 'active'"
                          type="warning"
                          size="small"
                          effect="plain"
                          class="detail-vis-tag"
                        >待完善</el-tag>
                        <el-tag
                          v-if="!isToolSkill && detail.publishStatus === 'open'"
                          type="success"
                          size="small"
                          effect="plain"
                          class="detail-vis-tag"
                        >已对外发布</el-tag>
                      </div>
                    </div>
                      <div v-if="hasHeaderManageActions" class="detail-info-actions">
                        <el-button
                          v-if="canManagePublish"
                          v-hasPermi="['know:skill:edit']"
                          v-show="detail.status !== 'active'"
                          size="small"
                          @click="doPublish"
                        >发布</el-button>
                        <el-button
                          v-if="canManagePublish && detail.status === 'active'"
                          v-hasPermi="['know:skill:edit']"
                          v-show="detail.publishStatus !== 'open'"
                          size="small"
                          @click="doExternalPublish"
                        >对外发布</el-button>
                        <el-button
                          v-if="detail.status === 'active' && detail.publishStatus === 'open' && detail.publishKey"
                          size="small"
                          @click="openPublishDetail"
                        >发布详情</el-button>
                        <el-button
                          v-if="canManagePublish && detail.publishStatus === 'open'"
                          v-hasPermi="['know:skill:edit']"
                          size="small"
                          @click="doExternalOffline"
                        >下线</el-button>
                      </div>
                      <el-button
                        v-if="detail.editable"
                        v-hasPermi="['know:skill:edit']"
                        size="small"
                        icon="el-icon-edit"
                        @click="startEditInfo"
                      >编辑</el-button>
                      <el-button
                        v-if="!isToolSkill && detail.status === 'active'"
                        v-hasPermi="['know:skill:use']"
                        size="small"
                        icon="el-icon-chat-dot-round"
                        class="detail-use-now-btn"
                        :disabled="skillDetailUseDisabled"
                        @click="goSkillChat"
                      >
                        立即使用
                      </el-button>
                      <el-button
                        v-if="showToolUseInChat"
                        size="small"
                        type="primary"
                        icon="el-icon-position"
                        class="detail-use-now-btn"
                        @click="goUseToolInChat"
                      >
                        在对话中使用
                      </el-button>
                    </div>
                  </div>
                <div class="detail-info-desc-row">
                  <p class="detail-desc" :title="detailDescTooltip || undefined">
                    {{ metaForm.description || '—' }}
                  </p>
                </div>
                <div class="detail-info-model-row">
                  <span class="detail-tool-model-label">绑定模型</span>
                  <span class="detail-tool-model-value">{{ boundModelName || '—' }}</span>
                </div>
              </div>
            </div>
          </template>
          <template v-else>
            <el-form
              ref="infoForm"
              :model="metaForm"
              :rules="infoRules"
              label-position="top"
              size="small"
              class="detail-info-edit-form"
            >
              <div class="detail-info-edit">
                <div class="detail-info-edit-icon">
                  <div class="icon-uploader detail-info-icon-uploader">
                    <image-upload
                      v-model="metaForm.iconUrl"
                      :limit="1"
                      :file-size="2"
                      accept="image/png,image/jpeg,.png,.jpg,.jpeg"
                    />
                  </div>
                </div>
                <div class="detail-info-edit-fields">
                  <el-form-item label="技能名称" prop="name">
                    <el-input v-model="metaForm.name" disabled />
                    <div class="hint">创建时的目录名，不可在此修改</div>
                  </el-form-item>
                  <el-form-item label="展示名称" prop="displayName">
                    <el-input v-model="metaForm.displayName" placeholder="例如：代码审查助手" />
                  </el-form-item>
                  <el-form-item label="技能描述" prop="description">
                    <el-input v-model="metaForm.description" type="textarea" :rows="4" resize="none" />
                  </el-form-item>
                  <el-form-item label="绑定模型" prop="modelId">
                    <el-select
                      v-model="metaForm.modelId"
                      :loading="modelLoading"
                      placeholder="请选择绑定的模型"
                      style="width: 100%"
                      popper-class="skill-model-select-popper"
                    >
                      <el-option
                        v-for="m in modelOptions"
                        :key="m.id"
                        :label="modelOptionLabel(m)"
                        :value="m.id"
                      >
                        <div class="skill-model-option">
                          <span class="skill-model-option__title">{{ modelOptionLabel(m) }}</span>
                          <span v-if="modelOptionDesc(m)" class="skill-model-option__desc">{{ modelOptionDesc(m) }}</span>
                        </div>
                      </el-option>
                    </el-select>
                    <p v-if="selectedModelDesc" class="skill-model-selected-desc">{{ selectedModelDesc }}</p>
                  </el-form-item>
                  <el-form-item label="标签">
                    <div class="skill-tag-editor">
                      <el-tag
                        v-for="(tag, index) in editTagList"
                        :key="tag + '-' + index"
                        closable
                        size="small"
                        class="skill-tag-editor__tag"
                        @close="removeEditTag(index)"
                      >{{ tag }}</el-tag>
                      <el-input
                        v-if="tagInputVisible"
                        ref="tagInput"
                        v-model="tagInputValue"
                        size="small"
                        class="skill-tag-editor__input"
                        placeholder="输入后回车"
                        @keyup.enter.native="confirmTagInput"
                        @blur="confirmTagInput"
                      />
                      <el-button
                        v-else
                        class="skill-tag-editor__add"
                        size="small"
                        icon="el-icon-plus"
                        @click="showTagInput"
                      >添加标签</el-button>
                    </div>
                  </el-form-item>
                  <el-form-item label="是否公开">
                    <div class="detail-public-row">
                      <el-switch v-model="metaForm.isPublic" />
                      <span class="hint">{{
                        metaForm.isPublic ? '公开（所有人可查看）' : '私有（仅本人可查看）'
                      }}</span>
                    </div>
                  </el-form-item>
                  <div class="detail-info-edit-actions">
                    <el-button
                      v-hasPermi="['know:skill:edit']"
                      type="primary"
                      size="small"
                      icon="el-icon-check"
                      :loading="saving"
                      @click="saveBasicInfoBand"
                    >保存</el-button>
                    <el-button size="small" @click="cancelEditInfo">取消</el-button>
                  </div>
                </div>
              </div>
            </el-form>
          </template>
        </div>
      </div>

      <div v-if="!detail.editable && detail.isPublic === 1" class="detail-readonly-outer">
        <p class="hint public-readonly-hint detail-readonly-banner">
          此技能为公开，仅可查看；您为作者且为私有时可在本页编辑{{ isToolSkill ? '基本信息' : '基本信息与文件' }}。
        </p>
      </div>
      <div class="detail-files-outer">
        <div class="detail-files-inner">
          <div v-if="!fileList.length" class="detail-file-empty-inner hint">尚无文件</div>
          <div
            v-else
            class="file-workbench file-workbench--detail"
            :class="{ 'file-workbench--tree-open': detailTreeDrawerOpen }"
          >
        <button
          type="button"
          class="detail-tree-mobile-btn"
          @click="detailTreeDrawerOpen = !detailTreeDrawerOpen"
        >
          <i class="el-icon-folder-opened" />
          <span>{{ detailTreeDrawerOpen ? '收起文件结构' : '文件结构' }}</span>
        </button>
        <div class="file-tree-pane">
          <div class="pane-title">文件结构</div>
          <el-tree
            :key="treePaneKey"
            ref="fileTree"
            :data="fileTreeData"
            :props="treeProps"
            node-key="id"
            :default-expanded-keys="treeExpandedKeys"
            highlight-current
            @node-click="onFileTreeNodeClick"
          >
            <span slot-scope="{ node, data }" class="tree-node-slot">
              <div
                v-if="['folder-references', 'folder-scripts', 'folder-assets'].indexOf(data.id) !== -1"
                class="tree-node-row"
              >
                <i
                  :class="[
                    'tree-node-icon',
                    'tree-node-icon--folder',
                    node.expanded ? 'el-icon-folder-opened' : 'el-icon-folder'
                  ]"
                />
                <span class="tree-node-txt">{{ data.label }}</span>
                <span v-if="detail.editable" class="tree-node-upload-wrap" @click.stop>
                  <el-upload
                    :action="uploadAction"
                    :headers="uploadHeaders"
                    :show-file-list="false"
                    :http-request="(opt) => detailFolderHttpRequest(opt, folderKindFromTreeId(data.id))"
                    :before-upload="beforeDetailFolderUpload"
                    :on-success="
                      (res, f) =>
                        onDetailFolderUploadSuccess(res, f, folderKindFromTreeId(data.id))
                    "
                    :on-error="onFolderUploadError"
                  >
                    <button
                      type="button"
                      class="tree-upload-btn tree-upload-btn--icon-only"
                      :title="folderUploadTitle(data.id)"
                    >
                      <i class="tree-upload-ico el-icon-upload2" aria-hidden="true" />
                    </button>
                  </el-upload>
                </span>
              </div>
              <div
                v-else-if="data.fileType === 'ref' || data.fileType === 'script' || data.fileType === 'asset' || data.fileType === 'workspace'"
                class="tree-node-row tree-node-file-row"
              >
                <i class="tree-node-icon el-icon-document" />
                <span class="tree-node-txt">{{ data.label }}</span>
                <el-button
                  v-if="detail.editable"
                  v-hasPermi="['know:skill:edit']"
                  class="tree-node-del-btn"
                  type="text"
                  size="mini"
                  icon="el-icon-delete"
                  title="从工作区删除"
                  @click.stop="deleteWorkspaceFileByPath(data.path, data.label)"
                />
              </div>
              <div v-else class="tree-node-line">
                <i :class="['tree-node-icon', treeNodeIconForSlot(node, data)]" />
                <span class="tree-node-txt">{{ data.label }}</span>
              </div>
            </span>
          </el-tree>
        </div>
        <div class="file-editor-pane file-editor-pane--detail">
          <template v-if="isSkillMdActive">
            <div class="editor-toolbar">
              <div class="editor-toolbar-start">
                <span class="editor-file-pill">
                  <i class="el-icon-document" />
                  SKILL.md
                  <span v-if="!detail.editable" class="skill-md-readonly-mark">(只读)</span>
                </span>
              </div>
              <div class="editor-toolbar-end">
                <div class="editor-mode-segmented">
                  <el-button-group>
                    <el-button
                      :type="skillEditorMode === 'source' ? 'primary' : 'default'"
                      size="small"
                      icon="el-icon-document"
                      @click="skillEditorMode = 'source'"
                    >源码</el-button>
                    <el-button
                      :type="skillEditorMode === 'preview' ? 'primary' : 'default'"
                      size="small"
                      icon="el-icon-view"
                      @click="skillEditorMode = 'preview'"
                    >预览</el-button>
                  </el-button-group>
                </div>
              </div>
            </div>
            <div v-show="skillEditorMode === 'source'" class="skill-md-editor-wrap detail-editor-body-wrap">
              <el-input
                ref="skillMdInput"
                v-model="form.skillMd"
                type="textarea"
                :rows="20"
                class="mono skill-md-input"
                :readonly="!detail.editable"
                placeholder="编写技能说明… 输入 / 或 { 可插入包内文件路径"
                @keydown.native="onSkillMdKeydown"
                @blur="onSkillMdBlur"
              />
              <ul
                v-show="pathSuggestOpen && pathSuggestList.length && detail.editable"
                class="md-path-suggest"
                @mousedown.prevent
              >
                <li
                  v-for="(p, i) in pathSuggestList"
                  :key="p + i"
                  :class="{ 'is-active': i === pathSuggestIndex }"
                  @mousedown.prevent="insertPathFromSuggest(p)"
                >
                  <span class="md-path-suggest__path">{{ p }}</span>
                </li>
              </ul>
            </div>
            <div
              v-show="skillEditorMode === 'preview'"
              class="md-preview"
              v-html="skillMdPreviewHtml"
            />
          </template>
          <template v-else-if="activeFileRow">
            <div class="editor-toolbar editor-toolbar--file-row">
              <span class="editor-file-pill text-cut">{{ activeFileRow.filePath }}</span>
              <el-button
                v-if="detail.editable"
                v-hasPermi="['know:skill:edit']"
                type="danger"
                size="small"
                icon="el-icon-delete"
                @click="removeActiveFolderFile"
              >删除</el-button>
            </div>
            <div class="skill-md-editor-wrap detail-editor-body-wrap">
              <el-input
                v-model="activeFileRow.fileContent"
                type="textarea"
                :rows="20"
                class="mono skill-md-input"
                :readonly="!detail.editable"
                :placeholder="fileRowPlaceholder"
              />
            </div>
          </template>
          <div v-else class="file-empty">请从左侧选择文件</div>
          <p
            v-if="isSkillMdActive && detail.editable && skillEditorMode === 'source'"
            class="hint file-hint"
          >
            提示：输入 <code>/</code> 可快速引用已上传的文件路径
          </p>
        </div>
          </div>
          <div class="detail-page-footer detail-workbench-footer">
            <el-button class="detail-footer-btn" @click="goBack">返回</el-button>
            <el-button
              v-if="detail.editable"
              v-hasPermi="['know:skill:edit']"
              class="detail-footer-btn"
              type="primary"
              :loading="saving"
              @click="save"
            >保存</el-button>
          </div>
        </div>
      </div>
      </template>
    </template>
  </div>
  </div>
</template>
<script>
import { mapGetters } from 'vuex'
import {
  getSkill,
  updateSkill,
  publishSkill,
  externalPublishSkill,
  externalOfflineSkill,
  deleteSkillWorkspaceFile
} from '@/api/skill'
import { resolveSkillIconUrl } from '@/utils/skillIcon'
import { partnerSettingsNavQuery } from '@/utils/partnerSettingsRoute'
import { agentChatSkillDetailId, isSkillMarketRoute, isMobileViewport, skillsPanelBasePath } from '@/utils/skillsPanelRoute'
import { listMyInstances, installCatalogSkill, listPartnerSkillModels } from '@/api/partner'
import request from '@/utils/request'
import { getToken } from '@/utils/auth'
import marked from 'marked'
import skillPathSuggest from '@/mixins/skillPathSuggest'

marked.setOptions({ gfm: true, breaks: true })

const TEXT_FILE_RE = /\.(md|txt|json|ya?ml|yml|sh|js|ts|xml|csv|html?|css|py|bat|cmd)$/i

function normPath(p) {
  if (p == null) return ''
  let s = String(p).replace(/\\/g, '/').trim()
  if (!s.startsWith('/')) s = '/' + s
  return s
}

function isSkillMdPath(p) {
  return /^\/skill\.md$/i.test(normPath(p))
}

function parseSkillTags(raw) {
  if (!raw) return []
  return String(raw)
    .split(/[,，]/)
    .map((s) => s.trim())
    .filter(Boolean)
}

export default {
  name: 'SkillDetail',
  inject: {
    agentChatSkillPanelApi: { default: null }
  },
  props: {
    embeddedSkillId: {
      type: [String, Number],
      default: ''
    }
  },
  mixins: [skillPathSuggest],
  data() {
    return {
      loading: false,
      saving: false,
      isEditingInfo: false,
      detail: {},
      detailIconBroken: false,
      metaForm: {
        name: '',
        displayName: '',
        description: '',
        iconUrl: '',
        tags: '',
        isPublic: false,
        modelId: null
      },
      infoRules: {
        name: [{ required: true, message: '请填写技能名称', trigger: 'blur' }],
        displayName: [{ required: true, message: '请填写展示名称', trigger: 'blur' }],
        description: [{ required: true, message: '请填写技能描述', trigger: 'blur' }]
      },
      _pendingFileText: '',
      fileList: [],
      activeFileId: 'SKILL.Md',
      skillEditorMode: 'source',
      form: { skillMd: '' },
      treeProps: { children: 'children', label: 'label' },
      detailTreeDrawerOpen: false,
      editTagList: [],
      tagInputVisible: false,
      tagInputValue: '',
      modelOptions: [],
      modelLoading: false
    }
  },
  computed: {
    ...mapGetters(['name']),
    fromPartner() {
      return !!(this.$route.meta && this.$route.meta.partnerDetail) || this.$route.query.from === 'partner'
    },
    isPartnerSettingsEmbedded() {
      const p = this.$route.path || ''
      return !!((this.$route.meta && this.$route.meta.partnerDetail)
        && (p.startsWith('/partner/settings') || p.startsWith('/skill-market')))
    },
    isAgentChatSkillPanel() {
      return !!(this.agentChatSkillPanelApi && this.agentChatSkillPanelApi.isEmbedded)
    },
    routeSkillId() {
      if (this.embeddedSkillId != null && String(this.embeddedSkillId) !== '') {
        return String(this.embeddedSkillId)
      }
      if (this.$route.params && this.$route.params.id != null) {
        return String(this.$route.params.id)
      }
      return agentChatSkillDetailId(this.$route)
    },
    isSkillPanelEmbedded() {
      return this.isPartnerSettingsEmbedded || this.isAgentChatSkillPanel
    },
    /** 工具型技能：无工作空间，仅基本信息+绑模型 */
    isToolSkill() {
      return (this.detail && this.detail.skillType) === 'tool'
    },
    /** 绑定模型名（detail 只带 modelId，需查模型列表映射；此处先尝试 catalog/install 返回的modelName，缺省显示 id） */
    boundModelName() {
      const d = this.detail || {}
      if (d.modelName) return d.modelName
      const id = d.modelId || (this.metaForm && this.metaForm.modelId)
      if (id && this.modelOptions.length) {
        const m = this.modelOptions.find((x) => String(x.id) === String(id))
        if (m) {
          return m.modelName + (m.providerName ? `（${m.providerName}）` : '')
        }
      }
      return id ? `模型 #${id}` : ''
    },
    /** 工具型技能已下线：不再提供“在对话中使用”入口 */
    showToolUseInChat() {
      return false
    },
    /** 作者可发布/对外发布（含公开技能）；与 editable 解耦 */
    canManagePublish() {
      const d = this.detail || {}
      if (d.canManagePublish === true) return true
      if (d.canManagePublish === false) return false
      const u = (this.name || '').trim()
      const owner = (d.createBy || '').trim()
      return !!u && !!owner && u === owner
    },
    /** 顶栏是否展示发布/下线等管理按钮组（工具型无对外发布） */
    hasHeaderManageActions() {
      if (this.isToolSkill) return false
      const d = this.detail || {}
      if (this.canManagePublish && d.status !== 'active') return true
      if (this.canManagePublish && d.status === 'active' && d.publishStatus !== 'open') return true
      if (d.status === 'active' && d.publishStatus === 'open' && d.publishKey) return true
      if (this.canManagePublish && d.publishStatus === 'open') return true
      return false
    },
    uploadAction() {
      return (process.env.VUE_APP_BASE_API || '') + '/common/upload'
    },
    uploadHeaders() {
      return { Authorization: 'Bearer ' + getToken() }
    },
    /** 私有技能：与列表卡片一致，仅作者可对话 */
    skillDetailUseDisabled() {
      const d = this.detail || {}
      if (!d.id || d.status !== 'active') return true
      if (d.isPublic === 1) return false
      const u = (this.name || '').trim()
      const owner = (d.createBy || '').trim()
      return !u || !owner || u !== owner
    },
    detailEditable() {
      return !!(this.detail && this.detail.editable)
    },
    showToolEditForm() {
      return this.isToolSkill && this.detailEditable
    },
    showToolReadonlyPanel() {
      return this.isToolSkill && !this.detailEditable
    },
    selectedModelDesc() {
      if (!this.metaForm.modelId) return ''
      const m = this.modelOptions.find((item) => String(item.id) === String(this.metaForm.modelId))
      return m ? this.modelOptionDesc(m) : ''
    },
    detailIconDisplayUrl() {
      return resolveSkillIconUrl(this.metaForm && this.metaForm.iconUrl)
    },
    rootTreeLabel() {
      const n =
        (this.metaForm && this.metaForm.name) ||
        (this.detail && this.detail.name) ||
        ''
      const t = String(n).trim()
      return t || '技能包'
    },
    /** true：仅 SKILL + 三者目录下的文件 → 沿用默认三文件夹树（未 zip 或非全量结构）；false：zip/全路径包 → 整块目录树回显 */
    skillDetailStandardLayout() {
      for (let i = 0; i < (this.fileList || []).length; i++) {
        const f = this.fileList[i]
        if (!f || !f.filePath) continue
        if (isSkillMdPath(f.filePath)) continue
        const p = normPath(f.filePath)
        if (!(p.startsWith('/references/') || p.startsWith('/scripts/') || p.startsWith('/assets/'))) {
          return false
        }
      }
      return true
    },
    /** 非标布局下 Trie 数据源（对标 create 页的 workspaceFlatFiles） */
    detailWorkspaceTreeItems() {
      return (this.fileList || [])
        .filter((f) => f && f.filePath && !isSkillMdPath(f.filePath))
        .map((f) => {
          const p = normPath(f.filePath)
          const segs = p.split('/').filter(Boolean)
          const name = segs.length ? segs[segs.length - 1] : 'file'
          return { name, path: p, content: f.fileContent }
        })
    },
    fileTreeData() {
      const skillMdNode = {
        id: 'SKILL.Md',
        label: 'SKILL.md',
        leaf: true,
        fileType: 'skill'
      }
      if (!this.skillDetailStandardLayout) {
        const children = this.buildPathTrieAsTreeNodes(this.detailWorkspaceTreeItems, '', 'workspace')
        children.push(skillMdNode)
        return [{ id: 'root', label: this.rootTreeLabel, children }]
      }
      const refChildren = this.buildPathTrieAsTreeNodes(this.refFiles, '/references', 'ref')
      const scriptChildren = this.buildPathTrieAsTreeNodes(this.scriptFiles, '/scripts', 'script')
      const assetChildren = this.buildPathTrieAsTreeNodes(this.assetFiles, '/assets', 'asset')
      return [
        {
          id: 'root',
          label: this.rootTreeLabel,
          children: [
            { id: 'folder-references', label: 'references', folder: true, children: refChildren },
            { id: 'folder-scripts', label: 'scripts', folder: true, children: scriptChildren },
            { id: 'folder-assets', label: 'assets', folder: true, children: assetChildren },
            skillMdNode
          ]
        }
      ]
    },
    treePaneKey() {
      const id = this.detail && this.detail.id
      const n = (this.fileList && this.fileList.length) || 0
      const lay = this.skillDetailStandardLayout ? 's' : 'f'
      return 'detail-tree-' + id + '-' + n + '-' + lay
    },
    treeExpandedKeys() {
      return ['root']
    },
    refFiles() {
      return this.fileList
        .filter(f => {
          const p = normPath(f.filePath)
          return p.startsWith('/references/') && p.length > '/references/'.length
        })
        .map(f => ({
          name: (f.filePath || '').split('/').filter(Boolean).pop() || 'file',
          path: normPath(f.filePath),
          content: f.fileContent
        }))
    },
    scriptFiles() {
      return this.fileList
        .filter(f => {
          const p = normPath(f.filePath)
          return p.startsWith('/scripts/') && p.length > '/scripts/'.length
        })
        .map(f => ({
          name: (f.filePath || '').split('/').filter(Boolean).pop() || 'file',
          path: normPath(f.filePath),
          content: f.fileContent
        }))
    },
    assetFiles() {
      return this.fileList
        .filter(f => {
          const p = normPath(f.filePath)
          return p.startsWith('/assets/') && p.length > '/assets/'.length
        })
        .map(f => ({
          name: (f.filePath || '').split('/').filter(Boolean).pop() || 'file',
          path: normPath(f.filePath),
          content: f.fileContent
        }))
    },
    isSkillMdActive() {
      return this.activeFileId === 'SKILL.Md'
    },
    activeFileRow() {
      if (this.isSkillMdActive) return null
      const aid = this.activeFileId
      return (
        this.fileList.find(
          f => !isSkillMdPath(f.filePath) && normPath(f.filePath) === normPath(aid)
        ) || null
      )
    },
    activeFileTextEditable() {
      const r = this.activeFileRow
      if (!r) return false
      const name = (r.filePath || '').split('/').filter(Boolean).pop() || ''
      return TEXT_FILE_RE.test(name)
    },
    fileRowPlaceholder() {
      if (!this.detail.editable) {
        return ''
      }
      return this.activeFileTextEditable ? '文本内容' : '该文件为二进制，仅回显；公开技能请下载或联系作者。'
    },
    skillMdPreviewHtml() {
      const raw = this.form.skillMd || ''
      try {
        return marked.parse(raw)
      } catch (e) {
        return '<p>预览失败</p>'
      }
    },
    tagPills() {
      const raw = (this.metaForm && this.metaForm.tags) || ''
      return raw
        .split(/[,，]/)
        .map((s) => s.trim())
        .filter(Boolean)
    },
    /** 单行省略时悬停可看全文 */
    detailDescTooltip() {
      const d = String(this.metaForm && this.metaForm.description != null ? this.metaForm.description : '').trim()
      return d || ''
    }
  },
  watch: {
    'form.skillMd'(v) {
      const row = this.fileList.find(f => isSkillMdPath(f.filePath))
      if (row) {
        row.fileContent = v
      }
    },
    activeFileId() {
      this.$nextTick(() => this.syncTreeCurrent())
    },
    skillEditorMode(v) {
      if (v !== 'source' || !this.detail.editable) {
        this.pathSuggestOpen = false
        this.unbindPathSuggestNativeListeners()
      } else {
        this.bindPathSuggestNativeListeners()
      }
    },
    'metaForm.iconUrl'() {
      this.detailIconBroken = false
    },
    routeSkillId() {
      this.load()
    }
  },
  created() {
    this.load()
  },
  methods: {
    onDetailIconError() {
      this.detailIconBroken = true
    },
    _pathSuggestScopeOk() {
      return this.detailEditable
    },
    normVirtPath(p) {
      let s = String(p == null ? '' : p).trim().replace(/\\/g, '/')
      while (s.includes('//')) s = s.replace(/\/+/g, '/')
      if (!s.startsWith('/')) s = '/' + s
      return s
    },
    buildPathTrieAsTreeNodes(fileItems, pathPrefix, fileType) {
      const base = String(pathPrefix || '')
        .replace(/\\/g, '/')
        .replace(/\/+$/, '')
      const rootTrie = { _d: {}, _files: [] }
      for (const f of fileItems || []) {
        const p = this.normVirtPath(f.path != null ? f.path : '')
        let rel = ''
        if (!base) {
          rel = p.replace(/^\/+/, '')
        } else if (p === base || p.startsWith(base + '/')) {
          rel = p === base ? '' : p.slice(base.length + 1)
        } else {
          continue
        }
        const parts = String(rel).split('/').filter(Boolean)
        if (!parts.length) continue
        let cur = rootTrie
        for (let i = 0; i < parts.length; i++) {
          const seg = parts[i]
          const isLast = i === parts.length - 1
          if (isLast) {
            cur._files.push({ seg, file: f })
          } else {
            if (!cur._d[seg]) cur._d[seg] = { _d: {}, _files: [] }
            cur = cur._d[seg]
          }
        }
      }
      return this.trieToElTreeChildren(rootTrie, base || '', fileType)
    },
    trieToElTreeChildren(trie, cumPathForIds, fileType) {
      const children = []
      Object.keys(trie._d || {})
        .sort((a, b) => a.localeCompare(b))
        .forEach((d) => {
          const cum = cumPathForIds === '' ? '/' + d : cumPathForIds + '/' + d
          children.push({
            id: 'dir:' + cum,
            label: d,
            folder: true,
            children: this.trieToElTreeChildren(trie._d[d], cum, fileType)
          })
        })
      ;(trie._files || [])
        .sort((a, b) => String(a.seg).localeCompare(String(b.seg)))
        .forEach(({ seg, file: fi }) => {
          children.push({
            id: fi.path,
            label: fi.name || seg,
            leaf: true,
            fileType,
            path: fi.path
          })
        })
      return children
    },
    /** 覆盖 mixin：非标包需列出全部路径供 SKILL.md `/` 补全 */
    allWorkspaceVirtualPaths() {
      const out = new Set()
      out.add('/SKILL.md')
      ;(this.fileList || []).forEach((f) => {
        if (!f || !f.filePath || isSkillMdPath(f.filePath)) return
        out.add(normPath(f.filePath))
      })
      return Array.from(out).sort((a, b) => a.localeCompare(b, 'en'))
    },
    treeNodeIconForSlot(node, data) {
      if (data.id === 'root' || data.folder) {
        return node.expanded ? 'el-icon-folder-opened' : 'el-icon-folder'
      }
      return 'el-icon-document'
    },
    folderKindFromTreeId(treeId) {
      if (treeId === 'folder-references') return 'ref'
      if (treeId === 'folder-scripts') return 'script'
      if (treeId === 'folder-assets') return 'asset'
      return 'ref'
    },
    folderUploadTitle(treeId) {
      if (treeId === 'folder-scripts') return '上传到 scripts'
      if (treeId === 'folder-assets') return '上传到 assets'
      return '上传到 references'
    },
    load() {
      const id = this.routeSkillId
      if (!id) return
      this.loading = true
      getSkill(id)
        .then(res => {
          if (!res || res.code !== 200 || !res.data) {
            this.$message.error((res && res.msg) || '加载失败')
            return
          }
          this.detail = res.data
          const d = this.detail
          this.metaForm = {
            name: d.name || '',
            displayName: d.displayName || '',
            description: d.description || '',
            iconUrl: d.iconUrl || '',
            tags: d.tags || '',
            isPublic: d.isPublic === 1,
            modelId: d.modelId || null
          }
          if (d.skillType === 'tool') {
            this.loadModelOptions('tool')
            if (d.editable) {
              this.editTagList = parseSkillTags(this.metaForm.tags)
              this.tagInputVisible = false
              this.tagInputValue = ''
            }
          } else {
            this.loadModelOptions('skill')
          }
          const files = d.files || []
          this.fileList = files.map((f, i) => ({
            filePath: f.filePath || f.file_path,
            fileContent:
              f.fileContent != null
                ? f.fileContent
                : f.file_content != null
                  ? f.file_content
                  : '',
            _key: 'f' + i + (f.filePath || f.file_path)
          }))
          this.ensureSkillMdRow()
          this.$nextTick(() => {
            this.form.skillMd = this.skillMdFromList()
          })
          this.activeFileId = 'SKILL.Md'
          this.skillEditorMode = d.editable ? 'source' : 'preview'
          this.isEditingInfo = false
          this.detailIconBroken = false
          if (isSkillMarketRoute(this.$route) && isMobileViewport()) {
            this._goChatWithSkillInstance()
          }
        })
        .finally(() => {
          this.loading = false
          this.$nextTick(() => {
            this.syncTreeCurrent()
            this.bindPathSuggestNativeListeners()
          })
        })
    },
    ensureSkillMdRow() {
      // 与 /SKILL.md 大小写无关；勿与 '/SKILL.Md' 字面比较，否则接口返回 /SKILL.md 会误判并多插空行，导致回显成空
      const has = this.fileList.some(f => isSkillMdPath(f.filePath))
      if (!has) {
        this.fileList.push({ _key: 'virtual-skill', filePath: '/SKILL.Md', fileContent: '' })
      }
    },
    skillMdFromList() {
      const r = this.fileList.find(f => isSkillMdPath(f.filePath))
      return (r && r.fileContent) != null ? r.fileContent : ''
    },
    syncTreeCurrent() {
      const tree = this.$refs.fileTree
      const v = this.activeFileId
      if (!tree || !v) return
      try {
        tree.setCurrentKey(v)
      } catch (e) {
        /* 树未就绪 */
      }
    },
    onFileTreeNodeClick(data) {
      if (data.id === 'root' || data.folder) return
      this.activeFileId = data.id
    },
    onMetaNameInput(v) {
      this.metaForm.name = (v || '')
        .toLowerCase()
        .replace(/[^a-z0-9_-]/g, '-')
        .replace(/-+/g, '-')
        .replace(/^[-_]+/, '')
    },
    save() {
      if (this.isEditingInfo && this.$refs.infoForm) {
        this.$refs.infoForm.validate((valid) => {
          if (!valid) return
          this._doSave()
        })
        return
      }
      this._doSave()
    },
    saveBasicInfoBand() {
      const form = this.$refs.infoForm
      if (!form) return
      if (this.isToolSkill && !this.metaForm.modelId) {
        this.$message.warning('请选择绑定模型')
        return
      }
      form.validate((valid) => {
        if (!valid) return
        this._doSave({ closeEditBand: true })
      })
    },
    goBack() {
      if (this.agentChatSkillPanelApi) {
        this.agentChatSkillPanelApi.openList()
        return
      }
      const rawFrom = this.$route.query.from
      if (this.fromPartner && rawFrom) {
        // 用 URL 解析保留 from 里的全部 query（uniqueKey/id/name/stage 等），避免 router.resolve 丢参
        const u = new URL(decodeURIComponent(rawFrom), window.location.origin)
        const query = {}
        u.searchParams.forEach((v, k) => { query[k] = v })
        this.$router.push({ path: u.pathname, query })
        return
      }
      if (this.fromPartner) {
        this.$router.push({
          path: skillsPanelBasePath(this.$route),
          query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
        })
        return
      }
      this.$router.push('/skillCenter')
    },
    /** 工具型技能已下线：保留方法兼容旧入口，实际不再触发 */
    goUseToolInChat() {
      if (!this.showToolUseInChat) return
      this._goChatWithSkillInstance()
    },
    /** 进入技能使用页：对话页技能 chip 已下线，不再回传 selectSkill */
    async _goChatWithSkillInstance() {
      if (this.isToolSkill) {
        this.$message.warning('工具型技能已下线，无法使用')
        return
      }
      const id = this.detail && this.detail.id
      if (!id) return
      const instanceId = await this.resolveSkillInstanceId()
      if (this.agentChatSkillPanelApi) this.agentChatSkillPanelApi.close()
      this.$router.push({
        path: '/skillCenter/use/' + id,
        query: instanceId ? { instanceId: String(instanceId) } : {}
      })
    },
    modelOptionLabel(m) {
      if (!m) return ''
      const name = m.modelName || ''
      const prov = m.providerName ? `（${m.providerName}）` : ''
      return name + prov
    },
    modelOptionDesc(m) {
      if (!m) return ''
      return String(m.modelDesc || m.model_desc || '').trim()
    },
    loadModelOptions(skillType) {
      const type = skillType || (this.isToolSkill ? 'tool' : 'skill')
      this.modelLoading = true
      return listPartnerSkillModels({ skillType: type })
        .then((res) => {
          this.modelOptions = (res && res.data) || []
        })
        .finally(() => {
          this.modelLoading = false
        })
    },
    /** 跳转技能使用页（技能聊天 / 流式对话，与列表「立即使用」一致） */
    async goSkillChat() {
      if (!this.detail || !this.detail.id || this.skillDetailUseDisabled) return
      if (this.fromPartner || this.agentChatSkillPanelApi) {
        await this._goChatWithSkillInstance()
        return
      }
      this.$router.push('/skillCenter/use/' + this.detail.id)
    },
    /** 根据当前技能 id 解析可用实例 id；没有实例时尝试安装公开技能 */
    async resolveSkillInstanceId() {
      const skillId = this.detail.id
      try {
        const res = await listMyInstances()
        const inst = ((res && res.data) || []).find(i => String(i.catalogSkillId) === String(skillId))
        if (inst && inst.instanceId) return inst.instanceId
      } catch (e) {
        // ignore
      }
      try {
        const res = await installCatalogSkill(skillId)
        if (res && res.code === 200 && res.data && res.data.instanceId) {
          if (!this.isToolSkill) {
            this.$message.success('已安装到个人工作空间')
          }
          return res.data.instanceId
        }
      } catch (e) {
        // ignore
      }
      this.$message.warning('暂无可用的技能实例')
      return null
    },
    startEditInfo() {
      if (!this.detail.editable) return
      this.editTagList = parseSkillTags(this.metaForm.tags)
      this.tagInputVisible = false
      this.tagInputValue = ''
      this.loadModelOptions(this.isToolSkill ? 'tool' : 'skill')
      this.isEditingInfo = true
    },
    showTagInput() {
      this.tagInputVisible = true
      this.$nextTick(() => {
        const input = this.$refs.tagInput
        if (input && input.$refs && input.$refs.input) {
          input.$refs.input.focus()
        }
      })
    },
    confirmTagInput() {
      const raw = (this.tagInputValue || '').trim()
      if (raw) {
        raw.split(/[,，]/)
          .map((s) => s.trim())
          .filter(Boolean)
          .forEach((tag) => {
            if (this.editTagList.indexOf(tag) === -1) {
              this.editTagList.push(tag)
            }
          })
      }
      this.tagInputVisible = false
      this.tagInputValue = ''
    },
    removeEditTag(index) {
      this.editTagList.splice(index, 1)
    },
    cancelEditInfo() {
      const d = this.detail
      this.metaForm = {
        name: d.name || '',
        displayName: d.displayName || '',
        description: d.description || '',
        iconUrl: d.iconUrl || '',
        tags: d.tags || '',
        isPublic: d.isPublic === 1,
        modelId: d.modelId || null
      }
      this.detailIconBroken = false
      this.editTagList = []
      this.tagInputVisible = false
      this.tagInputValue = ''
      this.isEditingInfo = false
      this.$nextTick(() => {
        if (this.$refs.infoForm) {
          this.$refs.infoForm.clearValidate()
        }
      })
    },
    _doSave(options = {}) {
      const { closeEditBand = false } = options
      this.saving = true
      const d = this.detail
      const row = this.fileList.find(f => isSkillMdPath(f.filePath))
      if (row) {
        row.fileContent = this.form.skillMd
      }
      const files = this.fileList.map((row) => {
        const p = normPath(row.filePath)
        const base = (row.filePath || '').split('/').filter(Boolean).pop() || ''
        const isText = TEXT_FILE_RE.test(base)
        if (isText) {
          return { path: p, content: row.fileContent != null ? row.fileContent : '' }
        }
        return { path: p }
      })
      const m = this.metaForm
      const icon = (m.iconUrl || '').trim()
      const body = {
        name: m.name,
        displayName: m.displayName,
        description: m.description,
        tags: this.editTagList.join(','),
        isPublic: !!m.isPublic
      }
      if (this.isToolSkill) {
        body.skillType = 'tool'
        body.modelId = m.modelId || null
        body.files = []
      } else {
        body.files = files
        body.modelId = m.modelId || null
      }
      if (icon) {
        body.iconUrl = icon
      }
      updateSkill(d.id, body)
        .then(() => {
          this.$message.success('已保存')
          if (closeEditBand) {
            this.isEditingInfo = false
          }
          this.load()
        })
        .finally(() => {
          this.saving = false
        })
    },
    doPublish() {
      publishSkill(this.detail.id)
        .then(() => {
          this.$message.success('已发布')
          this.load()
        })
    },
    doExternalPublish() {
      this.$confirm(
        '对外发布后将同时开通页面访问与 API 接入，用户可在「发布详情」中查看具体方式。确认发布？',
        '对外发布',
        { type: 'info', confirmButtonText: '确认发布', cancelButtonText: '取消' }
      )
        .then(() => externalPublishSkill(this.detail.id))
        .then((res) => {
          if (res && res.code === 200) {
            this.$message.success('对外发布成功')
            this.load()
            const key = res.data && res.data.publishKey
            if (key) {
              this.$confirm('是否打开发布详情页？', '发布成功', {
                confirmButtonText: '查看详情',
                cancelButtonText: '稍后',
                type: 'success'
              })
                .then(() => this.openPublishDetailByKey(key))
                .catch(() => {})
            }
          } else {
            this.$message.error((res && res.msg) || '对外发布失败')
          }
        })
        .catch((err) => {
          const msg = (err && err.response && err.response.data && err.response.data.msg) || (err && err.message)
          if (msg && msg !== 'cancel') {
            this.$message.error(msg)
          }
        })
    },
    doExternalOffline() {
      this.$confirm('下线后发布详情、页面与 API 将全部不可用，确认下线？', '对外下线', {
        type: 'warning',
        confirmButtonText: '确认下线',
        cancelButtonText: '取消'
      })
        .then(() => externalOfflineSkill(this.detail.id))
        .then(() => {
          this.$message.success('已下线')
          this.load()
        })
        .catch(() => {})
    },
    openPublishDetail() {
      if (!this.detail || !this.detail.publishKey) return
      this.openPublishDetailByKey(this.detail.publishKey)
    },
    openPublishDetailByKey(publishKey) {
      const basePath = (process.env.BASE_URL || '/').replace(/\/+$/, '') || ''
      const prefix = basePath ? basePath + '/' : '/'
      window.open(`${prefix}publish/skill/${publishKey}/detail`, '_blank')
    },
    /** 与服务器工作区目录一致，上传/删除用当前已保存的目录名，勿用未保存的 metaForm.name */
    skillWorkspaceName() {
      return (this.detail && this.detail.name) || (this.metaForm && this.metaForm.name) || ''
    },
    normalizeSkillWorkspaceUploadRes(res) {
      if (!res || typeof res !== 'object') return res
      const d = res.data
      if (d && typeof d === 'object' && !Array.isArray(d) && d !== null) {
        return { ...res, ...d }
      }
      return { ...res }
    },
    uploadResultPath(res) {
      if (!res || typeof res !== 'object') return ''
      if (res.fileName) return res.fileName
      if (res.data) {
        const dr = res.data
        if (typeof dr === 'string') return dr
        if (dr && dr.fileName) return dr.fileName
        if (dr && dr.url) return dr.url
      }
      return ''
    },
    isAjaxOk(res) {
      if (res == null) return false
      const c = res.code
      return c === 200 || c === '200' || Number(c) === 200
    },
    detailFolderHttpRequest(options, kind) {
      const name = this.skillWorkspaceName()
      if (!name) {
        return Promise.reject(new Error('no skill name'))
      }
      const { file } = options
      const formData = new FormData()
      formData.append('file', file)
      return request({
        url: '/know/skill/workspace/upload',
        method: 'post',
        data: formData,
        params: { name, kind }
      }).then((res) => this.normalizeSkillWorkspaceUploadRes(res))
    },
    beforeDetailFolderUpload(file) {
      this._pendingFileText = ''
      return new Promise((resolve) => {
        if (!this.skillWorkspaceName()) {
          this.$message.error('技能目录名无效，请刷新后重试')
          resolve(false)
          return
        }
        if (file.size / 1024 / 1024 > 10) {
          this.$message.error('单文件不超过 10MB')
          resolve(false)
          return
        }
        if (file.name.includes(',') || /[\\/]/.test(file.name)) {
          this.$message.error('文件名不能含逗号或路径分隔符')
          resolve(false)
          return
        }
        if (TEXT_FILE_RE.test(file.name)) {
          const reader = new FileReader()
          reader.onload = (e) => {
            this._pendingFileText = (e.target && e.target.result) || ''
            resolve(true)
          }
          reader.onerror = () => resolve(true)
          reader.readAsText(file, 'utf-8')
        } else {
          resolve(true)
        }
      })
    },
    onDetailFolderUploadSuccess(res, file, kind) {
      const r = this.normalizeSkillWorkspaceUploadRes(res)
      if (!this.isAjaxOk(r)) {
        this.$message.error((r && r.msg) || '上传失败')
        return
      }
      const name =
        (r && (r.name || r.originalFilename)) ||
        (file && (file.name || (file.raw && file.raw.name))) ||
        'file'
      let path = ''
      if (r) {
        const raw =
          r.path != null && String(r.path).trim() !== ''
            ? r.path
            : r.filePath != null && String(r.filePath).trim() !== ''
              ? r.filePath
              : r.virtualPath
        if (raw != null && String(raw).trim() !== '') {
          path = String(raw).replace(/\\/g, '/').trim()
        }
      }
      if (!path) {
        const base = kind === 'ref' ? 'references' : kind === 'script' ? 'scripts' : 'assets'
        path = `/${base}/${name}`
      }
      if (path && !path.startsWith('/')) {
        path = '/' + path
      }
      const contentFromServer = r && r.content != null ? r.content : null
      const text =
        contentFromServer != null && String(contentFromServer).length
          ? String(contentFromServer)
          : (this._pendingFileText != null ? this._pendingFileText : '')
      this.mergeFileIntoDetailList({ path: normPath(path), content: text })
      this._pendingFileText = ''
      this.activeFileId = normPath(path)
      this.$message.success('已上传')
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    mergeFileIntoDetailList({ path, content }) {
      const p = normPath(path)
      const i = this.fileList.findIndex((f) => normPath(f.filePath) === p)
      if (i >= 0) {
        this.$message.warning('已存在同名文件，已替换为本次上传')
        const next = this.fileList.slice()
        next[i] = { ...next[i], filePath: p, fileContent: content != null ? content : '' }
        this.fileList = next
        return
      }
      this.fileList = [
        ...this.fileList,
        { filePath: p, fileContent: content != null ? content : '', _key: 'up-' + p + Date.now() }
      ]
    },
    onFolderUploadError() {
      this._pendingFileText = ''
      this.$message.error('上传失败，请检查网络与登录状态')
    },
    deleteWorkspaceFileByPath(virtualPath, displayLabel) {
      if (!virtualPath) return
      const name = this.skillWorkspaceName()
      if (!name) {
        this.$message.warning('无法删除：技能目录名无效')
        return
      }
      const label = displayLabel || virtualPath
      this.$modal
        .confirm('确定从工作区删除「' + label + '」吗？')
        .then(() => {
          return deleteSkillWorkspaceFile({ name, path: virtualPath })
        })
        .then((res) => {
          if (this.isAjaxOk(res)) {
            const vp = normPath(virtualPath)
            this.fileList = this.fileList.filter((f) => normPath(f.filePath) !== vp)
            if (this.activeFileId && normPath(this.activeFileId) === vp) {
              this.activeFileId = 'SKILL.Md'
            }
            this.$message.success('已删除')
            this.$nextTick(() => this.syncTreeAfterFilesChange())
          }
        })
        .catch(() => {})
    },
    removeActiveFolderFile() {
      const r = this.activeFileRow
      if (!r || !r.filePath) return
      const p = normPath(r.filePath)
      const base = (r.filePath || '').split('/').filter(Boolean).pop() || p
      this.deleteWorkspaceFileByPath(p, base)
    },
    syncTreeAfterFilesChange() {
      this.syncTreeCurrent()
    }
  }
}
</script>
<style lang="scss" scoped>
@import '@/assets/styles/skill-panel-back.scss';

.skill-detail--embedded {
  min-height: 0;
  height: 100%;
  max-height: none;
  margin: 0;
  padding: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
}

.skill-detail.skill-detail--embedded {
  padding-bottom: 0;
}

.skill-detail {
  min-height: calc(100vh - 90px);
  display: flex;
  flex-direction: column;
  align-items: stretch;
  background: #fff;
  box-sizing: border-box;
  padding-bottom: 8px;
}
.detail-info-outer {
  flex-shrink: 0;
  padding: 0 24px 6px;
  box-sizing: border-box;
  position: relative;
  z-index: 1;
}
.detail-info-inner {
  max-width: 1280px;
  margin: 0 auto;
  padding: 12px 20px;
  box-sizing: border-box;
  background: var(--skill-bg-muted);
  border: 1px solid var(--skill-border-light);
  border-radius: var(--skill-radius-sm);
  position: relative;
}
.detail-info-desc-row {
  min-width: 0;
}
.detail-info-desc-row .detail-desc {
  margin: 0;
}
.detail-info-model-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  flex-wrap: wrap;
}
.detail-use-now-btn.el-button--small {
  height: 24px;
  padding: 0 10px !important;
  line-height: 22px !important;
  font-size: 12px !important;
  font-weight: 500;
  border-radius: 4px;
  box-sizing: border-box;
  border-color: #cbd5e1;
  color: #334155;
  background: #fff;
}
.detail-use-now-btn.el-button--small:hover,
.detail-use-now-btn.el-button--small:focus {
  color: #1e293b;
  border-color: #94a3b8;
  background: #f8fafc;
}
.detail-use-now-btn.el-button--small.is-disabled {
  color: #cbd5e1;
  border-color: #e2e8f0;
  background: #f8fafc;
}
.detail-use-now-btn.el-button--small ::v-deep [class*='el-icon-'] {
  font-size: 12px;
  line-height: 1;
}
.detail-use-now-btn.el-button--small ::v-deep span {
  line-height: 22px;
}
.detail-info-view {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.detail-info-icon {
  flex-shrink: 0;
}
.detail-info-icon-img {
  width: 52px;
  height: 52px;
  border-radius: 8px;
  object-fit: cover;
  display: block;
  box-sizing: border-box;
  border: 1px solid #e5e7eb;
  background: #fff;
  box-shadow:
    0 1px 2px rgba(15, 23, 42, 0.06),
    0 4px 12px rgba(15, 23, 42, 0.09);
}
.detail-info-icon-fallback {
  width: 52px;
  height: 52px;
  border-radius: 8px;
  box-sizing: border-box;
  background: linear-gradient(145deg, #f0f4fa 0%, #e2e8f0 100%);
  border: 1px solid #e5e7eb;
  box-shadow:
    0 1px 2px rgba(15, 23, 42, 0.06),
    0 4px 12px rgba(15, 23, 42, 0.09);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #8c9bb3;
}
.detail-info-icon-fallback__ico {
  font-size: 24px;
}
.detail-info-main {
  flex: 1;
  min-width: 0;
}
.detail-info-header {
  margin-bottom: 8px;
}
.detail-info-header__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 10px;
  min-width: 0;
}
.detail-info-header__row--title {
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.detail-info-header__title-block {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  flex: 1;
  min-width: 0;
}
.detail-info-header__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  flex-shrink: 0;
}
.detail-info-header__row--title .detail-display-name {
  flex: 0 1 auto;
  min-width: 0;
}
.detail-info-header__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-shrink: 0;
  max-width: 100%;
}
.detail-display-name {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: var(--skill-text);
}
.detail-owner {
  font-size: 13px;
  color: var(--skill-text-muted);
}
.detail-vis-tag {
  margin-right: 0;
}
/* 标题栏工具区 small 按钮统一尺寸（对外发布 / 编辑等） */
.detail-info-header__toolbar .el-button--small {
  height: 24px;
  padding: 0 8px !important;
  line-height: 22px !important;
  font-size: 12px !important;
  font-weight: normal;
  border-radius: 4px;
  box-sizing: border-box;
}
.detail-info-header__toolbar .el-button--small ::v-deep [class*='el-icon-'] {
  font-size: 12px;
  line-height: 1;
}
.detail-info-header__toolbar .el-button--small ::v-deep span {
  line-height: 22px;
}
.detail-info-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.detail-desc {
  font-size: 13px;
  line-height: 1.55;
  color: #606266;
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.detail-info-edit-form {
  max-width: 960px;
  margin: 0 auto;
}
.detail-info-edit {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}
.detail-info-edit-icon {
  flex-shrink: 0;
  width: 100px;
}
.detail-info-icon-uploader {
  line-height: 1;
}
.detail-info-icon-uploader ::v-deep .el-upload--picture-card {
  width: 80px;
  height: 80px;
  line-height: 78px;
}
.detail-info-icon-uploader ::v-deep .el-upload-list--picture-card .el-upload-list__item {
  width: 80px;
  height: 80px;
}
.detail-info-edit-fields {
  flex: 1;
  min-width: 0;
}
.detail-info-edit-actions {
  display: flex;
  gap: 8px;
  padding-top: 8px;
}
.skill-tag-editor {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-height: 32px;
}
.skill-tag-editor__tag {
  border-color: #d9ecff;
  background: #ecf5ff;
  color: #409eff;
}
.skill-tag-editor__input {
  width: 120px;
}
.skill-tag-editor__add {
  border-style: dashed;
  color: #909399;
  background: #fff;
}
.skill-tag-editor__add:hover,
.skill-tag-editor__add:focus {
  color: #409eff;
  border-color: #409eff;
  background: #f5f9ff;
}
.detail-public-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.detail-readonly-outer {
  flex-shrink: 0;
  padding: 12px 24px 0;
  box-sizing: border-box;
}
.detail-readonly-banner {
  margin: 0 auto;
  max-width: 1280px;
  box-sizing: border-box;
}
.detail-file-empty-inner {
  flex: 0 0 auto;
  padding: 40px 16px 20px;
  text-align: center;
  box-sizing: border-box;
}
.detail-tool-model-outer {
  padding: 16px 24px;
  box-sizing: border-box;
}
.detail-type-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
}
.detail-type-badge--tool {
  background: #fff7ed;
  color: #c2410c;
  border: 1px solid #fed7aa;
}
.skill-detail--tool {
  height: auto;
  min-height: 0;
}
.skill-detail--embedded.skill-detail--tool {
  overflow: hidden;
}
.skill-detail--tool .detail-info-outer {
  flex-shrink: 0;
}
.tool-detail-edit {
  display: flex;
  flex-direction: column;
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
}
.tool-detail-edit__form {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}
.tool-detail-edit__footer {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 10px;
  padding: 12px 24px 16px;
  border-top: 1px solid #f0f2f5;
  flex-shrink: 0;
}
.detail-tool-readonly-head {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  padding: 8px 24px 12px;
  box-sizing: border-box;
  max-width: 720px;
  margin: 0 auto;
  width: 100%;
}
.detail-tool-readonly-head__icon {
  flex-shrink: 0;
}
.detail-tool-readonly-head__main {
  flex: 1;
  min-width: 0;
}
.create-form-block {
  padding: 18px 20px 6px;
  border-bottom: 1px solid #f0f2f5;
}
.create-form-block--last {
  border-bottom: none;
  padding-bottom: 12px;
}
.create-form-block__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.create-form-block__title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  line-height: 1.3;
}
.create-form-block__head .create-form-block__title {
  margin-bottom: 0;
}
.create-form-block__meta {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}
.create-form-block__row {
  display: flex;
  gap: 16px;
}
.create-form-block__col {
  flex: 1 1 0;
  min-width: 0;
}
.create-form-extras {
  display: flex;
  align-items: flex-start;
  gap: 32px;
  flex-wrap: wrap;
}
.create-form-extras__icon,
.create-form-extras__public {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.create-form-extras__public {
  padding-top: 2px;
}
.create-form-extras__label {
  font-size: 12px;
  color: #606266;
  line-height: 1.2;
}
.create-form-figma ::v-deep .el-form-item {
  margin-bottom: 14px;
}
.create-form-figma ::v-deep .el-form-item__label {
  padding: 0 0 6px;
  line-height: 1.3;
}
.create-form-figma ::v-deep .el-form-item:last-child {
  margin-bottom: 0;
}
.input-skill-name ::v-deep input {
  font-family: Consolas, 'Courier New', monospace;
}
.skill-tag-editor {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-height: 32px;
}
.skill-tag-editor__tag {
  border-color: #d9ecff;
  background: #ecf5ff;
  color: #409eff;
}
.skill-tag-editor__input {
  width: 120px;
}
.skill-tag-editor__add {
  border-style: dashed;
  color: #909399;
  background: #fff;
}
.skill-model-selected-desc {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #909399;
}
.skill-model-option {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.skill-model-option__title {
  font-size: 13px;
  color: #303133;
  line-height: 1.35;
}
.skill-model-option__desc {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
  white-space: normal;
  word-break: break-word;
}
.detail-tool-panel {
  width: min(100%, 720px);
  margin: 0 auto;
  padding: 8px 24px 24px;
  box-sizing: border-box;
}
.detail-tool-usage {
  display: flex;
  gap: 12px;
  padding: 14px 16px;
  margin-bottom: 16px;
  border-radius: 10px;
  background: linear-gradient(135deg, #eff6ff 0%, #f8fafc 100%);
  border: 1px solid #dbeafe;
}
.detail-tool-usage__icon {
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: #fff;
  color: #2563eb;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  box-shadow: 0 1px 2px rgba(37, 99, 235, 0.12);
}
.detail-tool-usage__title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
}
.detail-tool-usage__desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.55;
  color: #475569;
}
.detail-tool-config-card {
  padding: 18px 20px;
  border-radius: 12px;
  background: #fff;
  border: 1px solid #e2e8f0;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.06);
}
.detail-tool-config-card__title {
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
}
.detail-tool-config-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.detail-tool-config-row {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 12px;
  align-items: baseline;
}
.detail-tool-config-row dt {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}
.detail-tool-config-row dd {
  margin: 0;
  font-size: 14px;
  color: #0f172a;
  word-break: break-word;
}
.detail-tool-code {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 13px;
  padding: 2px 6px;
  border-radius: 4px;
  background: #f1f5f9;
  color: #334155;
}
.detail-tool-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 20px;
  padding-top: 4px;
}
.detail-tool-model-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}
.detail-tool-model-label {
  color: #64748b;
  font-size: 13px;
}
.detail-tool-model-value {
  font-weight: 600;
  color: #0f172a;
}
.detail-tool-model-type {
  color: #94a3b8;
  font-size: 12px;
}

.detail-files-outer {
  flex: 1 1 auto;
  min-height: 0;
  padding: 10px 24px 16px;
  box-sizing: border-box;
  position: relative;
  z-index: 0;
  display: flex;
  flex-direction: column;
  border: none;
  box-shadow: none;
}
.detail-files-inner {
  width: min(100%, 1280px);
  flex: 1 1 auto;
  align-self: center;
  min-height: 0;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 12px;
  /* 极浅底色 + 低密度点阵（栏间空隙与内边距处可见） */
  background-color: #f5f8fc;
  background-image: radial-gradient(rgba(64, 126, 200, 0.075) 1px, transparent 0);
  background-size: 20px 20px;
}
.detail-files-inner > .detail-workbench-footer.detail-page-footer {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-left: -12px;
  margin-right: -12px;
  margin-bottom: -12px;
  margin-top: 2px;
  padding: 10px 20px;
  box-sizing: border-box;
  border-top: 1px solid #e4e7ed;
  background: rgba(255, 255, 255, 0.97);
  border-radius: 0 0 8px 8px;
}
.detail-footer-btn {
  min-width: 88px;
}
.skill-md-readonly-mark {
  margin-left: 6px;
  font-size: 12px;
  font-weight: normal;
  color: #909399;
}
.editor-toolbar .toolbar-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.editor-mode-segmented {
  padding: 4px;
  background: #f4f5f7;
  border-radius: 6px;
  border: 1px solid #e4e7ed;
}
.editor-mode-segmented ::v-deep .el-button-group .el-button {
  border: none;
  background: transparent;
  box-shadow: none;
}
.editor-mode-segmented ::v-deep .el-button-group .el-button--primary {
  background: #fff;
  color: #409eff;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
}
.icon-uploader {
  line-height: 1;
}
.m-t {
  margin-top: 16px;
}
.hint {
  color: #909399;
  font-size: 13px;
  line-height: 1.5;
}
.public-readonly-hint {
  padding: 8px 12px;
  background: #fdf6ec;
  border: 1px solid #faecd8;
  border-radius: 6px;
  color: #e6a23c;
}
/* 与创建页：文件区 1:3、树略灰底 */
/* 覆盖全局 .app-container 固定高度，避免编辑态信息区变高后文件工作台在盒内溢出叠在灰底上 */
/* 基本信息未展开编辑时锁定页面高度，让下方文件工作台占满剩余视口（编辑时出现长表单仍可增高滚动） */
.app-container.skill-detail.skill-detail--workbench:not(.skill-detail--info-editing) {
  height: calc(100vh - 90px);
  max-height: calc(100vh - 90px);
  min-height: calc(100vh - 90px);
  overflow: hidden;
}
.app-container.skill-detail.skill-detail--workbench.skill-detail--info-editing {
  height: auto;
  max-height: none;
  overflow: visible;
}
.skill-detail--workbench {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.file-workbench--detail {
  display: flex;
  align-items: stretch;
  gap: 16px;
  flex: 1 1 auto;
  min-height: 0;
  border-radius: 0;
  overflow: visible;
  background: transparent;
  border: none;
}
.skill-detail--workbench .file-tree-pane {
  width: auto;
  flex: 0 0 25%;
  max-width: 320px;
  min-width: 220px;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 12px 10px 10px;
  border: 1px solid var(--sc-border);
  border-radius: 6px;
  background: #f9fafb;
  border-right: none;
}
/* 左侧文件结构：与 create.vue 第二步 .file-tree-pane 一致 */
.skill-detail--workbench .pane-title {
  padding: 0 4px 10px;
  color: var(--sc-text);
  font-weight: 500;
  font-size: 11px;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree {
  font-size: 11px;
  background: transparent;
  padding: 6px 8px;
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
  border: none !important;
  outline: none;
  box-shadow: none;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree:focus,
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree:focus-visible {
  outline: none;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree-node__expand-icon {
  font-size: 11px;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree-node__content {
  height: auto;
  min-height: 24px;
  padding-top: 2px;
  padding-bottom: 2px;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-slot {
  display: block;
  width: 100%;
  min-width: 0;
  flex: 1;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-line {
  display: inline-flex;
  align-items: center;
  min-width: 0;
  flex: 1;
  font-size: 11px;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-icon {
  font-size: 13px;
  margin-right: 5px;
  flex-shrink: 0;
  color: #a8abb2;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-icon.el-icon-folder,
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-icon.el-icon-folder-opened {
  color: #e6a23c;
}
.skill-detail--workbench
  .file-tree-pane
  ::v-deep
  .el-tree-node.is-current
  > .el-tree-node__content
  .tree-node-icon.el-icon-folder,
.skill-detail--workbench
  .file-tree-pane
  ::v-deep
  .el-tree-node.is-current
  > .el-tree-node__content
  .tree-node-icon.el-icon-folder-opened {
  color: #c88216;
}
.skill-detail--workbench
  .file-tree-pane
  ::v-deep
  .el-tree-node.is-current
  > .el-tree-node__content
  .tree-node-icon.el-icon-document {
  color: var(--sc-primary);
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  flex: 1;
  min-width: 0;
  padding-right: 4px;
  box-sizing: border-box;
  gap: 0;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-txt {
  font-size: 11px;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-icon--folder.el-icon-folder,
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-icon--folder.el-icon-folder-opened {
  color: #e6a23c;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-upload-wrap {
  flex-shrink: 0;
  line-height: 1;
  display: flex;
  align-items: center;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-upload-wrap .el-upload {
  display: inline-block;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-upload-btn.tree-upload-btn--icon-only {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  margin: 0;
  border: 1px solid rgba(64, 158, 255, 0.4);
  border-radius: 4px;
  background: #fff;
  color: #409eff;
  font: inherit;
  line-height: 1;
  cursor: pointer;
  box-shadow: none;
  transition: background 0.15s, border-color 0.15s, color 0.15s;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-upload-ico {
  font-size: 10px;
  line-height: 1;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-upload-btn--icon-only:hover {
  background: rgba(64, 158, 255, 0.08);
  border-color: #79bbff;
  color: #337ecc;
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-upload-btn--icon-only:active {
  background: rgba(64, 158, 255, 0.12);
}
.skill-detail--workbench .file-tree-pane ::v-deep .tree-node-file-row .tree-node-del-btn {
  flex-shrink: 0;
  padding: 0 2px 0 4px;
  color: #f56c6c;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.2s ease, color 0.15s ease;
}
.skill-detail--workbench .file-tree-pane ::v-deep .el-tree-node__content:hover .tree-node-file-row .tree-node-del-btn {
  opacity: 1;
  pointer-events: auto;
}
.skill-detail--workbench
  .file-tree-pane
  ::v-deep
  .el-tree-node__content:hover
  .tree-node-file-row
  .tree-node-del-btn:hover {
  color: #f78989;
}
.skill-detail--workbench .file-editor-pane--detail {
  border: 1px solid var(--sc-border);
  border-radius: 6px;
  overflow: hidden;
}
.file-editor-pane--detail {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 0;
  background: var(--sc-surface);
  overflow: hidden;
}
.file-editor-pane--detail > .editor-toolbar {
  flex-shrink: 0;
}
.file-editor-pane--detail .editor-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.editor-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  flex-wrap: wrap;
}
.editor-toolbar-start {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.editor-toolbar-end {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-shrink: 0;
  gap: 8px;
  margin-left: auto;
}
.editor-file-pill {
  font-size: 14px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.editor-file-pill.text-cut {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.skill-md-editor-wrap {
  position: relative;
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  margin: 4px 12px 0 12px;
}
.skill-md-input {
  flex: 1 1 0;
  min-height: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
}
.skill-md-input ::v-deep .el-textarea {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-md-input ::v-deep .el-textarea__inner {
  flex: 1 1 auto;
  min-height: 200px;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.5;
  resize: none;
  box-sizing: border-box;
  padding: 12px 14px;
  /* 与表单弱分割：去默认描边/焦点环，用浅色底 */
  border: none !important;
  box-shadow: none !important;
  background: #f5f7fa;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.skill-md-input ::v-deep .el-textarea__inner::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}
.skill-md-input ::v-deep .el-textarea__inner:focus,
.skill-md-input ::v-deep .el-textarea__inner:hover {
  box-shadow: none !important;
  border: none !important;
}
.file-editor-pane--detail .el-input--medium ::v-deep .el-textarea__inner {
  border: none !important;
  box-shadow: none !important;
  background: #f5f7fa;
}
.md-path-suggest {
  position: absolute;
  z-index: 20;
  left: 0;
  right: 0;
  bottom: 0;
  max-height: min(42vh, 240px);
  min-height: 60px;
  margin: 0 2px 2px;
  padding: 4px 0;
  list-style: none;
  background: #fff;
  border: 1px solid var(--sc-border, #e4e7ed);
  border-radius: 6px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.1);
  overflow-y: auto;
  font-size: 12px;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.md-path-suggest::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}
.md-path-suggest li {
  padding: 6px 10px;
  margin: 0 4px;
  border-radius: 4px;
  cursor: pointer;
  color: #303133;
  word-break: break-all;
}
.md-path-suggest li:hover,
.md-path-suggest li.is-active {
  background: #ecf5ff;
  color: #409eff;
}
.md-path-suggest__path {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
}
.md-preview {
  flex: 1 1 0;
  min-height: 200px;
  overflow: auto;
  margin: 4px 12px 12px 12px;
  padding: 12px 14px;
  line-height: 1.6;
  font-size: 14px;
  color: #303133;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fafafa;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.md-preview::-webkit-scrollbar {
  width: 0;
  height: 0;
  display: none;
}
.md-preview ::v-deep pre {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  background: #f5f7fa;
  padding: 10px;
  border-radius: 4px;
}
.file-empty {
  padding: 24px 16px;
  color: #909399;
  text-align: center;
}
.file-hint {
  margin: 8px 12px 12px 12px;
  flex-shrink: 0;
}
.file-hint code {
  font-size: 12px;
  padding: 0 4px;
  background: #f0f0f0;
  border-radius: 3px;
}

.detail-tree-mobile-btn {
  display: none;
}

@media (max-width: 768px) {
  .detail-info-outer {
    padding: 0 12px 6px;
  }
  .detail-info-inner {
    padding: 12px 14px;
  }
  .detail-info-header__row--title {
    flex-direction: column;
    align-items: stretch;
  }
  .detail-info-header__title-block {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }
  .detail-info-header__toolbar {
    justify-content: flex-start;
  }
  .detail-files-outer,
  .detail-files-inner {
    padding-left: 12px;
    padding-right: 12px;
  }
  .file-workbench--detail {
    flex-direction: column;
    position: relative;
  }
  .detail-tree-mobile-btn {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    margin-bottom: 8px;
    padding: 8px 12px;
    border: 1px solid var(--skill-border);
    border-radius: var(--skill-radius-sm);
    background: var(--skill-bg-surface);
    color: var(--skill-text-secondary);
    font-size: 13px;
    cursor: pointer;
  }
  .file-workbench--detail .file-tree-pane {
    display: none;
    width: 100%;
    flex: none;
    max-width: none;
    min-width: 0;
    margin-bottom: 8px;
  }
  .file-workbench--detail.file-workbench--tree-open .file-tree-pane {
    display: flex;
  }
  .file-workbench--detail .file-editor-pane--detail {
    min-height: 50vh;
  }
}
</style>
