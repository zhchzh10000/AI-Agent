<template>
  <div :class="isSkillPanelEmbedded ? 'ps-main-body' : null">
  <div class="app-container skill-create" :class="{ 'skill-create--files': createStep === 1, 'skill-create--embedded': isSkillPanelEmbedded }">
    <div class="steps-section steps-section--figma">
      <div class="steps-figma-inner">
        <div class="steps-figma-item">
          <div
            :class="[
              'steps-figma-circle',
              createStep === 0 ? 'steps-figma-circle--current' : 'steps-figma-circle--done'
            ]"
          >
            <span v-if="createStep === 0">1</span>
            <i v-else class="el-icon-check" />
          </div>
          <span class="steps-figma-text" :class="{ 'is-em': createStep === 0 }">基本信息</span>
        </div>
        <div
          class="steps-figma-connector"
          :class="{ 'is-active': form.skillType !== 'tool' && createStep >= 1 }"
        />
        <div class="steps-figma-item">
          <div
            :class="[
              'steps-figma-circle',
              form.skillType === 'tool' || createStep === 0
                ? 'steps-figma-circle--todo'
                : 'steps-figma-circle--current'
            ]"
          >2</div>
          <span
            class="steps-figma-text"
            :class="{
              'is-em': form.skillType !== 'tool' && createStep === 1,
              'is-muted': form.skillType === 'tool' || createStep === 0
            }"
          >{{ form.skillType === 'tool' ? '完成创建' : '文件编写' }}</span>
        </div>
      </div>
    </div>

    <div
      class="create-layout"
      :class="{
        'create-layout--wide': createStep === 1,
        'create-layout--basic': createStep === 0
      }"
    >
      <div class="create-panel">
        <div
          class="form-section"
          :class="{
            'form-section--files': createStep === 1,
            'form-section--figma-basic': createStep === 0
          }"
        >
          <div v-show="createStep === 0" class="step-body step-body--basic">
            <el-form
              ref="cform"
              :model="form"
              :rules="rules"
              label-position="top"
              size="small"
              class="create-form-figma"
            >
              <section class="create-form-block">
                <div class="create-form-block__head">
                  <h3 class="create-form-block__title">创建类型</h3>
                  <span v-if="ownerDisplay" class="create-form-block__meta">所有者 {{ ownerDisplay }}</span>
                </div>
                <el-form-item label="类型" class="create-form-block__item--type">
                  <el-radio-group v-model="form.skillType" class="create-type-radio">
                    <el-radio label="skill" border>技能</el-radio>
                  </el-radio-group>
                  <span style="margin-left: 8px; color: #909399; font-size: 12px">工具型技能已下线</span>
                </el-form-item>
              </section>

              <section class="create-form-block">
                <h3 class="create-form-block__title">基础信息</h3>
                <div class="create-form-block__row">
                  <el-form-item label="展示名称" prop="displayName" class="create-form-block__col">
                    <el-input v-model="form.displayName" placeholder="例如：代码审查助手" />
                  </el-form-item>
                  <el-form-item label="技能名称" prop="name" class="create-form-block__col">
                    <el-input
                      v-model="form.name"
                      class="input-skill-name"
                      placeholder="例如：code-review-assistant 或 code_review_assistant"
                      @input="onNameInput"
                      @blur="onNameBlur"
                    />
                  </el-form-item>
                </div>
                <el-form-item label="技能描述" prop="description">
                  <el-input
                    v-model="form.description"
                    type="textarea"
                    :rows="3"
                    resize="none"
                    placeholder="简要说明用途与能力边界"
                  />
                </el-form-item>
              </section>

              <section class="create-form-block">
                <h3 class="create-form-block__title">能力与分类</h3>
                <el-form-item label="绑定模型">
                  <el-select
                    v-model="form.modelId"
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
                      v-for="(tag, index) in tagList"
                      :key="tag + '-' + index"
                      closable
                      size="small"
                      class="skill-tag-editor__tag"
                      @close="removeTag(index)"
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
                        v-model="form.iconUrl"
                        :limit="1"
                        :file-size="2"
                        :is-show-tip="false"
                        accept="image/png,image/jpeg,.png,.jpg,.jpeg"
                      />
                    </div>
                  </div>
                  <div class="create-form-extras__public">
                    <span class="create-form-extras__label">是否公开</span>
                    <el-switch v-model="form.isPublic" />
                  </div>
                </div>
              </section>
            </el-form>
          </div>
          <div v-show="createStep === 1" class="step-body step-body--files">
            <div class="skill-step2-action-bar">
              <div class="skill-step2-action-bar__intro">
                <span class="skill-step2-action-bar__title">调整技能包</span>
                <span class="skill-step2-action-bar__desc">
                  更换文件将覆盖当前工作区；对话编辑会结合现有 SKILL.md 按你的说明更新草稿。
                </span>
              </div>
              <div class="skill-step2-action-bar__btns">
                <el-button
                  type="primary"
                  plain
                  class="skill-step2-action-btn skill-step2-action-btn--upload"
                  icon="el-icon-upload2"
                  @click="openZipReuploadDialog"
                >
                  重新上传
                </el-button>
                <el-button
                  type="primary"
                  class="skill-step2-action-btn skill-step2-action-btn--chat"
                  icon="el-icon-chat-dot-round"
                  @click="openRegenerateChatDialog"
                >
                  对话编辑
                </el-button>
              </div>
            </div>
            <div
              class="file-workbench"
              :class="{ 'file-workbench--tree-open': createTreeDrawerOpen }"
            >
              <button
                type="button"
                class="create-tree-mobile-btn"
                @click="createTreeDrawerOpen = !createTreeDrawerOpen"
              >
                <i class="el-icon-folder-opened" />
                <span>{{ createTreeDrawerOpen ? '收起文件结构' : '文件结构' }}</span>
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
                      <span class="tree-node-upload-wrap" @click.stop>
                        <el-upload
                          :action="uploadAction"
                          :headers="uploadHeaders"
                          :show-file-list="false"
                          :http-request="(opt) => folderHttpRequest(opt, folderKindFromTreeId(data.id))"
                          :before-upload="(f) => beforeFolderFileUpload(f, folderKindFromTreeId(data.id))"
                          :on-success="(res, f) => onFolderUploadSuccess(res, f, folderKindFromTreeId(data.id))"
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
              <div class="file-editor-pane">
                <template v-if="isSkillMdActive">
                  <div class="editor-toolbar">
                    <div class="editor-toolbar-start">
                      <span class="editor-file-pill">
                        <i class="el-icon-document" />
                        SKILL.md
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
                  <div
                    v-show="skillEditorMode === 'source'"
                    class="skill-md-editor-wrap"
                  >
                    <el-input
                      ref="skillMdInput"
                      v-model="form.skillMd"
                      type="textarea"
                      :rows="20"
                      class="mono skill-md-input"
                      placeholder="编写技能说明… 输入 / 或 { 可插入包内文件路径"
                      @keydown.native="onSkillMdKeydown"
                      @blur="onSkillMdBlur"
                    />
                    <ul
                      v-show="pathSuggestOpen && pathSuggestList.length"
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
                <template v-else-if="activeFileRecord">
                  <div class="editor-toolbar">
                    <span class="editor-file-pill text-cut">{{ activeFileRecord.path }}</span>
                    <el-button type="danger" size="small" icon="el-icon-delete" @click="removeActiveFolderFile">删除</el-button>
                  </div>
                  <el-input
                    v-model="activeFileRecord.content"
                    type="textarea"
                    :rows="18"
                    class="mono"
                    :readonly="!activeFileTextEditable"
                    :placeholder="activeFileTextEditable ? '文本内容（将写入技能包）' : '该文件为二进制，仅保存路径；也可删除后重传。'"
                  />
                </template>
                <div v-else class="file-empty">请从左侧选择 SKILL.md 或已上传文件</div>
                <p v-if="isSkillMdActive && skillEditorMode === 'source'" class="hint file-hint">
                  提示：输入 <code>/</code> 可快速引用已上传的文件路径
                </p>
              </div>
            </div>
          </div>
          <div class="footer-actions footer-actions--figma">
            <template v-if="createStep === 0">
              <el-button class="footer-btn" @click="onCancelCreate">取消</el-button>
              <el-button
                v-if="form.skillType !== 'tool'"
                class="footer-btn"
                type="primary"
                @click="nextStep"
              >下一步</el-button>
              <el-button
                v-else
                class="footer-btn"
                type="primary"
                :loading="submitting"
                @click="submitCreate"
              >完成创建</el-button>
            </template>
            <template v-else>
              <el-button class="footer-btn" @click="createStep = 0">上一步</el-button>
              <el-button class="footer-btn" type="primary" :loading="submitting" @click="submitCreate">完成创建</el-button>
            </template>
          </div>
        </div>
      </div>
    </div>

    <el-dialog
      :visible.sync="zipImportVisible"
      width="512px"
      append-to-body
      :show-close="false"
      custom-class="skill-zip-import-dialog"
      @closed="onZipImportDialogClosed"
    >
      <template slot="title">
        <div class="zip-dialog-title-row">
          <span class="zip-dialog-title-text">上传技能压缩包</span>
          <button
            type="button"
            class="zip-dialog-close"
            aria-label="关闭"
            @click="zipImportVisible = false"
          >
            <i class="el-icon-close" />
          </button>
        </div>
      </template>

      <div class="zip-dialog-body">
        <input
          ref="zipFileInput"
          type="file"
          accept=".zip,application/zip"
          class="zip-dialog-file-input"
          @change="onZipFileInputChange"
        >

        <div
          class="zip-drop-zone"
          :class="{ 'is-dragging': zipDropActive }"
          @dragover.prevent="onZipDragOver"
          @dragleave.prevent="onZipDragLeave"
          @drop.prevent="onZipDrop"
        >
          <template v-if="zipImportSelectedFile">
            <div class="zip-file-picked">
              <i class="el-icon-folder-opened zip-file-picked__ico" />
              <p class="zip-file-picked__name">{{ zipImportSelectedFile.name }}</p>
              <p class="zip-file-picked__size">{{ zipFileSizeText }}</p>
              <el-button size="small" plain class="zip-file-picked__re" @click="clearZipSelection">重新选择</el-button>
            </div>
          </template>
          <template v-else>
            <div class="zip-drop-empty">
              <i class="el-icon-upload2 zip-drop-empty__ico" />
              <p class="zip-drop-empty__title">拖拽文件到此处或点击上传</p>
              <p class="zip-drop-empty__sub">支持 .zip，最大 50MB；需含 SKILL.md（根目录或唯一一层子目录内）</p>
              <el-button size="small" plain class="zip-drop-empty__btn" @click="openZipFilePicker">选择文件</el-button>
            </div>
          </template>
        </div>

        <div v-if="zipImportError" class="zip-import-err">
          <i class="el-icon-warning-outline" />
          <span>{{ zipImportError }}</span>
        </div>

        <div class="zip-import-tip-box">
          <p v-if="!zipImportReuploadMode" class="zip-import-tip-box__txt">
            💡 也可不上传压缩包：点击「一键生成」将先创建工作区并建立<strong>草稿技能 skillId</strong>，再根据基本信息生成 SKILL.md 与附属草稿并<strong>写入磁盘</strong>；点「继续」则创建空白工作区（同样有草稿便于对话编辑）。上传并确认则由服务端解压并覆盖当前英文名对应目录。
          </p>
          <p v-else class="zip-import-tip-box__txt">
            💡 须先选择新的技能压缩包，再点「确认上传」：解压后将覆盖当前工作区。
          </p>
        </div>
      </div>

      <span slot="footer" class="zip-dialog-footer" :class="{ 'zip-dialog-footer--no-generate': zipImportReuploadMode }">
        <el-button
          v-if="!zipImportReuploadMode"
          class="zip-footer-btn-generate"
          :type="zipImportLeftPending ? 'primary' : 'default'"
          :plain="!zipImportLeftPending"
          icon="el-icon-magic-stick"
          :disabled="zipImportBusy"
          :loading="zipImportLeftPending"
          @click="zipDialogOneClickGenerate"
        >
          {{
            zipImportLeftPending
              ? '生成中 ' + zipImportGenerateElapsedSec + 's'
              : '一键生成'
          }}
        </el-button>
        <el-button
          type="primary"
          :loading="zipImportBusy && !zipImportLeftPending"
          :disabled="zipImportConfirmDisabled"
          @click="confirmZipImportProceed"
        >
          {{ zipImportPrimaryLabel }}
        </el-button>
      </span>
    </el-dialog>

    <el-dialog
      title="对话编辑技能"
      :visible.sync="regenerateChatVisible"
      width="560px"
      append-to-body
      custom-class="skill-regenerate-chat-dialog"
      @closed="onRegenerateChatDialogClosed"
    >
      <p class="regenerate-chat-hint">
        说明你想如何调整当前技能。发送后会<strong>入库会话消息</strong>并调用 mock-stream（可带 refineSkill）；流结束后会从磁盘重新载入工作区。具体是否改 SKILL 内容由技能模型/部署侧约定决定。
      </p>
      <div class="regenerate-chat-toolbar">
        <el-button type="text" size="small" class="regenerate-chat-clear" @click="clearRegenerateChatHistory">
          清空对话
        </el-button>
      </div>
      <div ref="regenerateChatScroll" class="regenerate-chat-messages">
        <template v-if="regenerateChatMessages.length">
          <div
            v-for="(m, i) in regenerateChatMessages"
            :key="i"
            :class="['regenerate-chat-msg', 'regenerate-chat-msg--' + m.role]"
          >
            <span class="regenerate-chat-msg-role">{{ m.role === 'user' ? '你' : '助手' }}</span>
            <div class="regenerate-chat-msg-body">{{ m.content }}</div>
          </div>
        </template>
        <div v-else class="regenerate-chat-empty">暂无消息，在下方输入修改说明并发送。</div>
      </div>
      <el-input
        v-model="regenerateChatInput"
        type="textarea"
        :rows="4"
        maxlength="2000"
        show-word-limit
        placeholder="例如：把「使用说明」写得更短，并补充一个放到 scripts/ 下的示例脚本说明…"
        class="regenerate-chat-input"
        @keydown.native="onRegenerateChatKeydown"
      />
      <span slot="footer" class="regenerate-chat-footer">
        <el-button @click="regenerateChatVisible = false">关闭</el-button>
        <el-button
          type="primary"
          :loading="regenerateChatSending"
          :disabled="!regenerateChatInputTrimmed"
          @click="sendRegenerateChat"
        >发送</el-button>
      </span>
    </el-dialog>
  </div>
  </div>
</template>
<script>
import {
  addSkill,
  initSkillWorkspace,
  importSkillWorkspaceZip,
  mergeSkillWorkspaceFiles,
  saveSkillWorkspaceSkillMd,
  deleteSkillWorkspaceFile,
  generateSkillMd,
  skillChatSend,
  skillChatCreateSession,
  skillChatAppendMessage,
  skillChatGetMessages
} from '@/api/skill'
import { listPartnerSkillModels } from '@/api/partner'
import { partnerSettingsNavQuery } from '@/utils/partnerSettingsRoute'
import { skillsPanelNavQuery, isSkillMarketRoute, isMobileViewport, skillsPanelBasePath } from '@/utils/skillsPanelRoute'
import { mapGetters } from 'vuex'
import { getToken } from '@/utils/auth'
import request from '@/utils/request'
import marked from 'marked'
import skillPathSuggest from '@/mixins/skillPathSuggest'
import {
  normalizeSkillGenerateFileItems,
  skillWorkspaceBucketForPath,
  isSkillPackSkillMdVirtualPath
} from '@/utils/skillGenerateWorkspace'

marked.setOptions({ gfm: true, breaks: true })

const TEXT_FILE_RE = /\.(md|txt|json|ya?ml|yml|sh|js|ts|xml|csv|html?|css|py|bat|cmd)$/i

export default {
  name: 'SkillCreate',
  inject: {
    agentChatSkillPanelApi: { default: null }
  },
  mixins: [skillPathSuggest],
  data() {
    return {
      createStep: 0,
      submitting: false,
      skillEditorMode: 'source',
      activeFileId: 'SKILL.md',
      /** references 下已上传文件 */
      refFiles: [],
      /** scripts 下已上传文件 */
      scriptFiles: [],
      /** zip / 非标工作区：根下全部文件的扁平列表（含任意子目录）；与 ref/script/asset 互斥展示 */
      workspaceFlatFiles: [],
      /** assets 下资源文件（与 references/scripts 同级） */
      assetFiles: [],
      /** 临时：beforeUpload 异步读入的文本 */
      _pendingFileText: '',
      _skillMdSyncTimer: null,
      /** 上传 zip 弹窗：左侧「一键生成」请求进行中（与右侧上传/继续区分 loading） */
      zipImportLeftPending: false,
      /** 弹窗内一键生成已进行秒数（配合 loading 文案） */
      zipImportGenerateElapsedSec: 0,
      _zipImportGenerateTimerId: null,
      /** 填写基本信息 → 下一步：可选 zip 导入 */
      zipImportVisible: false,
      /** 与 Figma Make 上传框一致：本地选中的 zip File */
      zipImportSelectedFile: null,
      zipImportBusy: false,
      zipDropActive: false,
      zipImportError: '',
      /** 第二步「重新上传」打开的弹窗：隐藏一键生成，须上传 zip */
      zipImportReuploadMode: false,
      /** 已从 zip/跳过 初始化进入文件步骤：同一次创建里再退回基本信息点后「下一步」不再弹上传框（技能名变更则恢复弹窗） */
      hasPassedZipGate: false,
      /** 进入文件步骤时所绑定的技能目录名（小写英文名），用于与当前 form.name 比较 */
      zipGateSkillName: '',
      /** 第二步「对话编辑」弹窗 */
      regenerateChatVisible: false,
      regenerateChatMessages: [],
      regenerateChatInput: '',
      regenerateChatSending: false,
      /** 与工作区草稿 ai_skill.id 对齐，用于会话 mock-stream（随 init/zip/state 回填） */
      refineChatSkillId: null,
      /** 对话编辑会话；清空对话后重置 */
      refineChatSessionId: null,
      tagList: [],
      tagInputVisible: false,
      tagInputValue: '',
      form: {
        name: '',
        displayName: '',
        description: '',
        isPublic: false,
        iconUrl: '',
        skillMd: '# 新技能\n\n## 使用说明\n\n',
        skillType: 'skill',
        modelId: null
      },
      /** 可绑定模型列表（按 skillType 过滤：skill→技能模型，tool→流模型） */
      modelOptions: [],
      modelLoading: false,
      treeProps: { children: 'children', label: 'label' },
      createTreeDrawerOpen: false,
      rules: {
        name: [{ required: true, message: '请填写技能名称', trigger: 'blur' }],
        displayName: [{ required: true, message: '请填写展示名称', trigger: 'blur' }],
        description: [{ required: true, message: '请填写技能描述', trigger: 'blur' }]
      }
    }
  },
  computed: {
    ...mapGetters(['name', 'nickName']),
    fromPartner() {
      return !!(this.$route.meta && this.$route.meta.partnerCreate) || this.$route.query.from === 'partner'
    },
    isPartnerSettingsEmbedded() {
      const p = this.$route.path || ''
      return !!((this.$route.meta && this.$route.meta.partnerCreate)
        && (p.startsWith('/partner/settings') || p.startsWith('/skill-market')))
    },
    isAgentChatSkillPanel() {
      return !!(this.agentChatSkillPanelApi && this.agentChatSkillPanelApi.isEmbedded)
    },
    isSkillPanelEmbedded() {
      return this.isPartnerSettingsEmbedded || this.isAgentChatSkillPanel
    },
    uploadAction() {
      return (process.env.VUE_APP_BASE_API || '') + '/common/upload'
    },
    uploadHeaders() {
      return { Authorization: 'Bearer ' + getToken() }
    },
    ownerDisplay() {
      const a = (this.nickName || '').trim()
      const b = (this.name || '').trim()
      if (a && b && a !== b) return `${a}（${b}）`
      return a || b || '—'
    },
    rootTreeLabel() {
      return (this.form.name || '技能包').trim() || '技能包'
    },
    fileTreeData() {
      const skillMdNode = { id: 'SKILL.md', label: 'SKILL.md', leaf: true, fileType: 'skill' }
      if ((this.workspaceFlatFiles || []).length > 0) {
        const children = this.buildPathTrieAsTreeNodes(this.workspaceFlatFiles, '', 'workspace')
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
    treeExpandedKeys() {
      return ['root']
    },
    isSkillMdActive() {
      return this.activeFileId === 'SKILL.md'
    },
    activeFileRecord() {
      if (this.isSkillMdActive) return null
      if ((this.workspaceFlatFiles || []).length > 0) {
        return this.workspaceFlatFiles.find((f) => f.path === this.activeFileId) || null
      }
      const inRef = this.refFiles.find((f) => f.path === this.activeFileId)
      if (inRef) return inRef
      const inScript = this.scriptFiles.find((f) => f.path === this.activeFileId)
      if (inScript) return inScript
      return this.assetFiles.find((f) => f.path === this.activeFileId) || null
    },
    activeFileTextEditable() {
      const r = this.activeFileRecord
      if (!r) return false
      return TEXT_FILE_RE.test(r.name || '')
    },
    skillMdPreviewHtml() {
      const raw = this.form.skillMd || ''
      try {
        return marked.parse(raw)
      } catch (e) {
        return '<p>预览失败</p>'
      }
    },
    /** 仅在步骤/技能名变化时重建树；文件增删由插槽随 fileTreeData 自动更新（避免 render-content 子级不刷新） */
    treePaneKey() {
      return 'tree-' + this.createStep + '-' + (this.form.name || 'x')
    },
    /** Zip 导入弹框主按钮文案（对齐 Figma UploadSkillDialog） */
    zipImportPrimaryLabel() {
      if (this.zipImportBusy && !this.zipImportLeftPending) {
        if (this.zipImportReuploadMode) {
          return '解析中…'
        }
        return this.zipImportSelectedFile ? '解析中…' : '处理中…'
      }
      if (this.zipImportReuploadMode) {
        return '确认上传'
      }
      return this.zipImportSelectedFile ? '确认上传' : '继续'
    },
    /** 第二步重新上传：必须选了 zip 才能点确认上传 */
    zipImportConfirmDisabled() {
      if (this.zipImportBusy) return false
      return !!this.zipImportReuploadMode && !this.zipImportSelectedFile
    },
    zipFileSizeText() {
      const f = this.zipImportSelectedFile
      if (!f || f.size == null) return ''
      const mb = f.size / (1024 * 1024)
      return (mb >= 0.01 ? mb.toFixed(2) : '<0.01') + ' MB'
    },
    regenerateChatInputTrimmed() {
      return (this.regenerateChatInput || '').trim()
    },
    tagsPayload() {
      return this.tagList.join(',')
    },
    selectedModelDesc() {
      if (!this.form.modelId) return ''
      const m = this.modelOptions.find((item) => item.id === this.form.modelId)
      return m ? this.modelOptionDesc(m) : ''
    }
  },
  watch: {
    'form.skillType'(val) {
      // 类型切换：重新加载对应模型列表，并清空已选（类型不匹配）
      this.form.modelId = null
      this.loadModelOptions()
      if (val === 'tool' && this.createStep === 1) {
        this.createStep = 0
      }
    },
    createStep(v) {
      if (v === 1) {
        this.$nextTick(() => {
          this.syncTreeCurrent()
          this.bindPathSuggestNativeListeners()
        })
      } else {
        this.unbindPathSuggestNativeListeners()
      }
    },
    activeFileId() {
      this.$nextTick(() => {
        this.syncTreeCurrent()
        this.bindPathSuggestNativeListeners()
      })
    },
    refFiles() {
      this.pruneActiveFile()
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    scriptFiles() {
      this.pruneActiveFile()
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    assetFiles() {
      this.pruneActiveFile()
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    workspaceFlatFiles() {
      this.pruneActiveFile()
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    'form.skillMd'() {
      this.scheduleSyncSkillMdToDisk()
    },
    skillEditorMode(v) {
      if (v !== 'source') {
        this.pathSuggestOpen = false
        this.unbindPathSuggestNativeListeners()
      } else {
        this.bindPathSuggestNativeListeners()
      }
    }
  },
  created() {
    if (isSkillMarketRoute(this.$route) && isMobileViewport()) {
      this.$router.replace({
        path: '/skill-market',
        query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
      })
    }
  },
  mounted() {
    this.loadModelOptions()
    this.$nextTick(() => {
      this.syncTreeCurrent()
      this.bindPathSuggestNativeListeners()
    })
  },
  beforeDestroy() {
    if (this._skillMdSyncTimer) {
      clearTimeout(this._skillMdSyncTimer)
    }
    this._clearZipImportGenerateTimer()
  },
  methods: {
    /** 按 skillType 加载可绑定模型：skill→技能模型，tool→流模型 */
    async loadModelOptions() {
      this.modelLoading = true
      try {
        const res = await listPartnerSkillModels({ skillType: this.form.skillType })
        if (res && res.code === 200) {
          this.modelOptions = res.data || []
          // 当前已选模型不在新列表里则清空
          if (this.form.modelId && !this.modelOptions.some(m => m.id === this.form.modelId)) {
            this.form.modelId = null
          }
        } else {
          this.modelOptions = []
        }
      } catch (e) {
        this.modelOptions = []
      } finally {
        this.modelLoading = false
      }
    },
    /** init / reload 传入，用于同步服务端草稿 ai_skill 元信息与 skillId */
    draftWorkspaceInitPayload() {
      return {
        name: this.form.name,
        displayName: this.form.displayName,
        description: this.form.description != null ? this.form.description : '',
        tags: this.tagsPayload != null ? this.tagsPayload : '',
        isPublic: this.form.isPublic === true
      }
    },
    onCancelCreate() {
      this.exitCreateFlow()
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
            if (this.tagList.indexOf(tag) === -1) {
              this.tagList.push(tag)
            }
          })
      }
      this.tagInputVisible = false
      this.tagInputValue = ''
    },
    removeTag(index) {
      this.tagList.splice(index, 1)
    },
    exitCreateFlow() {
      if (this.agentChatSkillPanelApi) {
        this.agentChatSkillPanelApi.openList()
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
    syncTreeCurrent() {
      const tree = this.$refs.fileTree
      const v = this.activeFileId
      if (!tree || !v) return
      try {
        tree.setCurrentKey(v)
      } catch (e) {
        /* 树未就绪或节点暂不可选 */
      }
    },
    /** 文件列表增删后 el-tree 可能丢当前高亮，在 nextTick 后补选 */
    syncTreeAfterFilesChange() {
      if (this.createStep !== 1) return
      this.$nextTick(() => this.syncTreeCurrent())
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
        const p = this.normVirtPath(f.path)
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
    folderKindFromTreeId(id) {
      if (id === 'folder-scripts') return 'script'
      if (id === 'folder-assets') return 'asset'
      return 'ref'
    },
    folderUploadTitle(id) {
      if (id === 'folder-scripts') return '上传到 scripts'
      if (id === 'folder-assets') return '上传到 assets'
      return '上传到 references'
    },
    treeNodeIconForSlot(node, data) {
      if (data.id === 'root' || data.folder) {
        return node.expanded ? 'el-icon-folder-opened' : 'el-icon-folder'
      }
      return 'el-icon-document'
    },
    pruneActiveFile() {
      if (this.activeFileId === 'SKILL.md') return
      if ((this.workspaceFlatFiles || []).length > 0) {
        const ok = this.workspaceFlatFiles.some((f) => f.path === this.activeFileId)
        if (!ok) this.activeFileId = 'SKILL.md'
        return
      }
      const ok =
        this.refFiles.some((f) => f.path === this.activeFileId) ||
        this.scriptFiles.some((f) => f.path === this.activeFileId) ||
        this.assetFiles.some((f) => f.path === this.activeFileId)
      if (!ok) this.activeFileId = 'SKILL.md'
    },
    onNameInput(v) {
      // 输入过程中仅规范化非法字符；末尾 -/_ 在 blur/提交时再去掉，否则无法连续输入「code-review」「code_review」
      this.form.name = (v || '')
        .toLowerCase()
        .replace(/[^a-z0-9_-]/g, '-')
        .replace(/-+/g, '-')
        .replace(/^[-_]+/, '')
    },
    onNameBlur() {
      if (this.form.name) {
        this.form.name = this.form.name.replace(/[-_]+$/, '')
      }
    },
    onFileTreeNodeClick(data) {
      if (data.placeholder) return
      if (data.id === 'root' || data.folder) return
      this.activeFileId = data.id
    },
    beforeFolderFileUpload(file, kind) {
      this._uploadKind = kind
      this._pendingFileText = ''
      return new Promise((resolve) => {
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
    /** 与 addEditPage 等一致：fileName、path 可能在根上或 res.data 里；合并后供 el-upload 使用 */
    normalizeSkillWorkspaceUploadRes(res) {
      if (!res || typeof res !== 'object') return res
      const d = res.data
      if (d && typeof d === 'object' && !Array.isArray(d) && d !== null) {
        return { ...res, ...d }
      }
      return { ...res }
    },
    /**
     * 工作区相对路径：上传到 profile/skill-workspace/…/references|scripts/
     * 注意：el-upload 在 httpRequest 返回 Promise 时会再执行 req.then(options.onSuccess)。
     * 若此处再手动调用 onSuccess，会触发两次成功回调，第二次 res 为 undefined，导致误报「上传失败」。
     * 正确做法：只 return 归一化后的结果，由组件统一调 onSuccess/onError。
     */
    folderHttpRequest(options, kind) {
      this._uploadKind = kind
      const { file } = options
      const formData = new FormData()
      formData.append('file', file)
      return request({
        url: '/know/skill/workspace/upload',
        method: 'post',
        data: formData,
        params: { name: this.form.name, kind: kind }
      }).then((res) => this.normalizeSkillWorkspaceUploadRes(res))
    },
    /** 接口可能返回 fileName 在根上或包在 data 里（同 addEditPage） */
    uploadResultPath(res) {
      if (!res || typeof res !== 'object') return ''
      if (res.fileName) return res.fileName
      if (res.data) {
        const d = res.data
        if (typeof d === 'string') return d
        if (d && d.fileName) return d.fileName
        if (d && d.url) return d.url
      }
      return ''
    },
    isAjaxOk(res) {
      if (res == null) return false
      const c = res.code
      return c === 200 || c === '200' || Number(c) === 200
    },
    onFolderUploadSuccess(res, file, kind) {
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
      const serverPath =
        this.uploadResultPath(r) || (r && r.serverPath) || name
      const contentFromServer = r && r.content != null ? r.content : null
      const text =
        contentFromServer != null && String(contentFromServer).length
          ? String(contentFromServer)
          : (this._pendingFileText != null ? this._pendingFileText : '')
      const item = {
        name,
        path,
        serverPath,
        content: text
      }
      if ((this.workspaceFlatFiles || []).length > 0) {
        this.workspaceFlatFiles = this.mergeFileIntoList(this.workspaceFlatFiles, item)
      } else if (kind === 'ref') {
        this.refFiles = this.mergeFileIntoList(this.refFiles, item)
      } else if (kind === 'script') {
        this.scriptFiles = this.mergeFileIntoList(this.scriptFiles, item)
      } else {
        this.assetFiles = this.mergeFileIntoList(this.assetFiles, item)
      }
      this._pendingFileText = ''
      this.activeFileId = path
      this.$message.success('已上传')
      this.$nextTick(() => this.syncTreeAfterFilesChange())
    },
    /** 新数组引用，保证树与右侧编辑区能立刻刷新 */
    mergeFileIntoList(list, item, options = {}) {
      const { silentDuplicate = false } = options
      const arr = list || []
      const i = arr.findIndex((x) => x.path === item.path)
      if (i >= 0) {
        if (!silentDuplicate) {
          this.$message.warning('已存在同名文件，已替换为本次上传')
        }
        return arr.map((x, idx) => (idx === i ? item : x))
      }
      return [...arr, item]
    },
    onFolderUploadError() {
      this._pendingFileText = ''
      this.$message.error('上传失败，请检查网络与登录状态')
    },
    /** 删除工作区文件：接口 + 左右列表/树；可在树节点或右侧面板调用 */
    deleteWorkspaceFileByPath(virtualPath, displayLabel) {
      if (!virtualPath) return
      if (!this.form.name) {
        this.$message.warning('技能名称缺失，无法删除')
        return
      }
      const label = displayLabel || virtualPath
      this.$modal
        .confirm('确定从工作区删除「' + label + '」吗？')
        .then(() => {
          return deleteSkillWorkspaceFile({ name: this.form.name, path: virtualPath })
        })
        .then((res) => {
          if (this.isAjaxOk(res)) {
            this.refFiles = (this.refFiles || []).filter((f) => f.path !== virtualPath)
            this.scriptFiles = (this.scriptFiles || []).filter((f) => f.path !== virtualPath)
            this.assetFiles = (this.assetFiles || []).filter((f) => f.path !== virtualPath)
            this.workspaceFlatFiles = (this.workspaceFlatFiles || []).filter((f) => f.path !== virtualPath)
            if (this.activeFileId === virtualPath) {
              this.activeFileId = 'SKILL.md'
            }
            this.$message.success('已删除')
            this.$nextTick(() => this.syncTreeAfterFilesChange())
          }
        })
        .catch(() => {})
    },
    removeActiveFolderFile() {
      const r = this.activeFileRecord
      if (!r) return
      this.deleteWorkspaceFileByPath(r.path, r.name)
    },
    /**
     * 解析一键生成接口响应并写入表单与工作区列表。
     * @returns {{ ok: boolean, extraFiles?: number }}
     */
    mergeGenerateSkillMdIntoWorkspace(res) {
      const d = res && res.data
      const fileItemsRaw = normalizeSkillGenerateFileItems(d && d.files)
      const fileItems = fileItemsRaw.filter((it) => !isSkillPackSkillMdVirtualPath(it.path))
      const okContent = d && d.content != null
      const okFiles = fileItems.length > 0
      if (!(res && (res.code === 200 || res.code === '200') && d && (okContent || okFiles))) {
        return { ok: false }
      }
      if (okContent) {
        this.form.skillMd = d.content
      }
      this.applyGenerateSkillFilesToWorkspace(fileItems)
      return { ok: true, extraFiles: fileItems.length }
    },
    /** 将一键生成返回的 files 落到工作区（与 zip 三分栏 / workspaceFlatFiles 约定一致） */
    applyGenerateSkillFilesToWorkspace(items) {
      if (!items || !items.length) return
      const silent = { silentDuplicate: true }
      if ((this.workspaceFlatFiles || []).length > 0) {
        let wf = [...(this.workspaceFlatFiles || [])]
        items.forEach((item) => {
          wf = this.mergeFileIntoList(wf, item, silent)
        })
        this.workspaceFlatFiles = wf
        return
      }
      const hasOther = items.some((it) => skillWorkspaceBucketForPath(it.path) === 'other')
      if (hasOther) {
        let wf = []
        ;(this.refFiles || []).forEach((f) => {
          wf = this.mergeFileIntoList(wf, { ...f }, silent)
        })
        ;(this.scriptFiles || []).forEach((f) => {
          wf = this.mergeFileIntoList(wf, { ...f }, silent)
        })
        ;(this.assetFiles || []).forEach((f) => {
          wf = this.mergeFileIntoList(wf, { ...f }, silent)
        })
        items.forEach((item) => {
          wf = this.mergeFileIntoList(wf, item, silent)
        })
        this.workspaceFlatFiles = wf
        this.refFiles = []
        this.scriptFiles = []
        this.assetFiles = []
        return
      }
      items.forEach((item) => {
        const b = skillWorkspaceBucketForPath(item.path)
        if (b === 'ref') this.refFiles = this.mergeFileIntoList(this.refFiles || [], item, silent)
        else if (b === 'script') {
          this.scriptFiles = this.mergeFileIntoList(this.scriptFiles || [], item, silent)
        } else if (b === 'asset') {
          this.assetFiles = this.mergeFileIntoList(this.assetFiles || [], item, silent)
        }
      })
    },
    buildSkillFiles() {
      const out = [{ path: '/SKILL.md', content: this.form.skillMd || '' }]
      const basenameFromPath = (p) => {
        if (!p || typeof p !== 'string') return ''
        const seg = p.split(/[/\\]/).filter(Boolean)
        return seg.length ? seg[seg.length - 1] : ''
      }
      const appendPackFile = (f) => {
        if (!f || !f.path) return
        const rawName = (f.name && String(f.name).trim()) ? String(f.name).trim() : basenameFromPath(f.path)
        const isText = TEXT_FILE_RE.test(rawName)
        if (isText) {
          out.push({ path: f.path, content: f.content != null ? f.content : '' })
        } else {
          /* 二进制未在 JSON 中带字节；完成创建时由服务端从清空前快照恢复 */
          out.push({ path: f.path })
        }
      }
      if ((this.workspaceFlatFiles || []).length > 0) {
        ;(this.workspaceFlatFiles || []).forEach(appendPackFile)
        return out
      }
      this.refFiles.forEach(appendPackFile)
      this.scriptFiles.forEach(appendPackFile)
      this.assetFiles.forEach(appendPackFile)
      return out
    },
    nextStep() {
      this.$refs.cform.validate((valid) => {
        if (!valid) return
        const nm = (this.form.name || '').trim()
        if (
          this.hasPassedZipGate &&
          nm &&
          nm === this.zipGateSkillName
        ) {
          this.createStep = 1
          this.$nextTick(() => {
            this.syncTreeCurrent()
            this.bindPathSuggestNativeListeners()
          })
          return
        }
        this.resetZipImportUi()
        this.zipImportReuploadMode = false
        this.zipImportVisible = true
      })
    },
    resetZipImportUi() {
      this.zipImportSelectedFile = null
      this.zipImportError = ''
      this.zipDropActive = false
      this.$nextTick(() => {
        const input = this.$refs.zipFileInput
        if (input) input.value = ''
      })
    },
    onZipImportDialogClosed() {
      this.resetZipImportUi()
      this.zipImportReuploadMode = false
    },
    /** 程序化触发隐藏 input；模板曾引用但未实现，导致「选择文件」无响应 */
    openZipFilePicker(ev) {
      if (ev) {
        ev.stopPropagation()
        ev.preventDefault()
      }
      const input = this.$refs.zipFileInput
      if (input && typeof input.click === 'function') {
        input.click()
      }
    },
    applyZipFileCandidate(file) {
      this.zipImportError = ''
      if (!file || !file.name) return
      const n = file.name.toLowerCase()
      if (!n.endsWith('.zip')) {
        this.zipImportError = '请选择 .zip 压缩包'
        return
      }
      const max = 50 * 1024 * 1024
      if (file.size > max) {
        this.zipImportError = '文件超过 50MB 上限'
        return
      }
      this.zipImportSelectedFile = file
    },
    onZipFileInputChange(ev) {
      const files = ev && ev.target && ev.target.files
      if (!files || !files.length) return
      this.applyZipFileCandidate(files[0])
      ev.target.value = ''
    },
    onZipDragOver() {
      this.zipDropActive = true
    },
    onZipDragLeave() {
      this.zipDropActive = false
    },
    onZipDrop(ev) {
      this.zipDropActive = false
      const dt = ev && ev.dataTransfer
      const files = dt && dt.files
      const f = files && files.length ? files[0] : null
      if (f) this.applyZipFileCandidate(f)
    },
    clearZipSelection() {
      this.zipImportSelectedFile = null
      this.zipImportError = ''
      this.$nextTick(() => {
        const input = this.$refs.zipFileInput
        if (input) input.value = ''
      })
    },
    /** 第二步：再次打开上传技能压缩包弹窗 */
    openZipReuploadDialog() {
      if (!this.form.name) {
        this.$message.warning('技能名称缺失，请先填写基本信息')
        return
      }
      this.resetZipImportUi()
      this.zipImportReuploadMode = true
      this.zipImportVisible = true
    },
    async openRegenerateChatDialog() {
      if (!this.form.name) {
        this.$message.warning('技能名称缺失，请先填写基本信息')
        return
      }
      this.regenerateChatVisible = true
      if (this.refineChatSessionId && this.refineChatSkillId) {
        try {
          const res = await skillChatGetMessages(this.refineChatSessionId)
          if (this.isAjaxOk(res) && Array.isArray(res.data)) {
            this.regenerateChatMessages = res.data.map((m) => ({
              role: (m.role || 'user').toLowerCase(),
              content: m.content != null ? String(m.content) : ''
            }))
          }
        } catch (e) {
          /* 忽略：保留本地未同步列表 */
        }
      }
      this.$nextTick(() => this.scrollRegenerateChatToBottom())
    },
    clearRegenerateChatHistory() {
      this.regenerateChatMessages = []
      this.refineChatSessionId = null
    },
    onRegenerateChatDialogClosed() {
      if (this.regenerateChatSending) return
      this.regenerateChatInput = ''
    },
    scrollRegenerateChatToBottom() {
      this.$nextTick(() => {
        const el = this.$refs.regenerateChatScroll
        if (el && typeof el.scrollTop !== 'undefined') {
          el.scrollTop = el.scrollHeight
        }
      })
    },
    onRegenerateChatKeydown(e) {
      if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
        e.preventDefault()
        this.sendRegenerateChat()
      }
    },
    async ensureRefineChatSkillId() {
      if (this.refineChatSkillId != null && this.refineChatSkillId !== '') return
      try {
        const res = await initSkillWorkspace(this.draftWorkspaceInitPayload())
        if (res && res.code === 200 && res.data) {
          this.applyWorkspaceStateFromServer(res.data)
        }
      } catch (e) {
        /* 忽略：sendRegenerateChat 内再提示 */
      }
    },
    async sendRegenerateChat() {
      const text = this.regenerateChatInputTrimmed
      if (!text || this.regenerateChatSending) return
      if (!this.form.name) {
        this.$message.warning('技能名称缺失')
        return
      }
      await this.ensureRefineChatSkillId()
      if (this.refineChatSkillId == null || this.refineChatSkillId === '') {
        this.$message.warning(
          '当前缺少草稿技能 ID，请先在工作区向导中点击「下一步」初始化目录（或导入 zip）。'
        )
        return
      }
      this.regenerateChatSending = true
      this.regenerateChatMessages.push({ role: 'user', content: text })
      this.regenerateChatInput = ''
      this.scrollRegenerateChatToBottom()
      try {
        let sessionId = this.refineChatSessionId
        if (!sessionId) {
          const cre = await skillChatCreateSession(this.refineChatSkillId, '对话编辑')
          if (!(cre && cre.code === 200 && cre.data && cre.data.id)) {
            this.$message.error((cre && cre.msg) || '创建会话失败')
            return
          }
          sessionId = cre.data.id
          this.refineChatSessionId = sessionId
        }
        const appendUser = await skillChatAppendMessage({
          sessionId,
          role: 'user',
          content: text
        })
        if (!(appendUser && appendUser.code === 200)) {
          this.$message.error((appendUser && appendUser.msg) || '保存用户消息失败')
          return
        }
        const userMessageId = appendUser.data && appendUser.data.id
        if (!userMessageId) {
          this.$message.error('无法定位用户消息')
          return
        }
        const sendRes = await skillChatSend({
          skillId: this.refineChatSkillId,
          sessionId,
          userMessageId,
          message: text,
          attachmentUrls: [],
          refineSkill: true
        })
        if (!(sendRes && sendRes.code === 200)) {
          throw new Error((sendRes && sendRes.msg) || '对话失败')
        }
        const reload = await initSkillWorkspace(this.draftWorkspaceInitPayload())
        if (reload && reload.code === 200 && reload.data) {
          this.applyWorkspaceStateFromServer(reload.data)
        }
        const assistantRow = sendRes.data && sendRes.data.assistantMessage
        const trimmedReply =
          assistantRow && assistantRow.content && String(assistantRow.content).trim()
            ? String(assistantRow.content).trim()
            : ''
        const displayText =
          trimmedReply || '已按你的说明处理，请查看左侧工作区与 SKILL.md。'
        this.regenerateChatMessages.push({
          role: 'assistant',
          content: displayText
        })
        this.$message.success('已同步工作区')
        this.$nextTick(() => {
          this.syncTreeAfterFilesChange()
          this.scrollRegenerateChatToBottom()
        })
      } catch (e) {
        this.$message.error((e && e.message) || '对话编辑失败，请稍后重试')
      } finally {
        this.regenerateChatSending = false
      }
    },
    _clearZipImportGenerateTimer() {
      if (this._zipImportGenerateTimerId) {
        clearInterval(this._zipImportGenerateTimerId)
        this._zipImportGenerateTimerId = null
      }
    },
    /** 压缩包弹窗：一键生成（先 init 工作区，再请求模型生成 SKILL.md / 关联文件并进入编写步骤） */
    zipDialogOneClickGenerate() {
      if (this.zipImportBusy) return
      this.clearZipSelection()
      this.zipImportBusy = true
      this.zipImportLeftPending = true
      this._clearZipImportGenerateTimer()
      this.zipImportGenerateElapsedSec = 0
      this._zipImportGenerateTimerId = setInterval(() => {
        this.zipImportGenerateElapsedSec += 1
      }, 1000)
      const done = () => {
        this._clearZipImportGenerateTimer()
        this.zipImportGenerateElapsedSec = 0
        this.zipImportBusy = false
        this.zipImportLeftPending = false
      }
      const goStepFiles = () => {
        this.hasPassedZipGate = true
        this.zipGateSkillName = (this.form.name || '').trim()
        this.createStep = 1
        this.activeFileId = 'SKILL.md'
        this.skillEditorMode = 'source'
        this.zipImportVisible = false
      }
      initSkillWorkspace(this.draftWorkspaceInitPayload())
        .then((res) => {
          if (!(res && res.code === 200 && res.data)) {
            this.$message.error((res && res.msg) || '工作区初始化失败')
            return Promise.reject(new Error('init'))
          }
          this.applyWorkspaceStateFromServer(res.data)
          return generateSkillMd({
            name: this.form.name,
            displayName: this.form.displayName,
            description: this.form.description,
            tags: this.tagsPayload
          })
        })
        .then(async (genRes) => {
          const merged = this.mergeGenerateSkillMdIntoWorkspace(genRes)
          if (!merged.ok) {
            this.$message.warning((genRes && genRes.msg) || '未返回内容，请稍后再试')
            return
          }
          try {
            await saveSkillWorkspaceSkillMd({
              name: this.form.name,
              content: this.form.skillMd || ''
            })
            const d = genRes && genRes.data
            const fileItemsDisk = normalizeSkillGenerateFileItems(d && d.files).filter(
              (it) => !isSkillPackSkillMdVirtualPath(it.path)
            )
            if (fileItemsDisk.length) {
              await mergeSkillWorkspaceFiles({
                name: this.form.name,
                files: fileItemsDisk.map((it) => ({
                  path: it.path,
                  content: it.content != null ? it.content : ''
                }))
              })
            }
          } catch (persistErr) {
            this.$message.warning((persistErr && persistErr.message) || '附属文件写入磁盘失败')
            return
          }
          const n = merged.extraFiles || 0
          const hint =
            n > 0
              ? `已生成 SKILL.md 草稿并已写入 ${n} 个关联文件（含磁盘），可在源码中继续编辑`
              : '已生成 SKILL.md 草稿，可在源码中继续编辑'
          this.$message.success(hint)
          goStepFiles()
          this.$nextTick(() => this.syncTreeAfterFilesChange())
        })
        .catch(() => {})
        .finally(done)
    },
    confirmZipImportProceed() {
      if (this.zipImportBusy) return
      const file = this.zipImportSelectedFile
      if (this.zipImportReuploadMode && !file) {
        this.$message.warning('请先选择技能压缩包（.zip）')
        return
      }
      this.zipImportBusy = true
      const finish = () => {
        this.zipImportBusy = false
      }
      const goStepFiles = () => {
        this.hasPassedZipGate = true
        this.zipGateSkillName = (this.form.name || '').trim()
        this.createStep = 1
        this.activeFileId = 'SKILL.md'
        this.skillEditorMode = 'source'
        this.zipImportVisible = false
      }
      if (file) {
        const formData = new FormData()
        formData.append('file', file)
        importSkillWorkspaceZip(formData, {
          name: this.form.name,
          displayName: this.form.displayName || ''
        })
          .then(res => {
            if (res && res.code === 200 && res.data) {
              this.applyWorkspaceStateFromServer(res.data)
              goStepFiles()
              this.$message.success((res.msg || '').trim() || '已解压并导入工作区')
            } else {
              this.$message.error((res && res.msg) || '导入失败')
            }
          })
          .catch(() => {})
          .finally(finish)
        return
      }
      initSkillWorkspace(this.draftWorkspaceInitPayload())
        .then(res => {
          if (res && res.code === 200 && res.data) {
            this.applyWorkspaceStateFromServer(res.data)
            goStepFiles()
          }
        })
        .catch(() => {})
        .finally(finish)
    },
    applyWorkspaceStateFromServer(st) {
      if (!st) return
      const kid =
        st.skillId != null
          ? st.skillId
          : st.skill_id != null
            ? st.skill_id
            : st.id != null &&
                (typeof st.id === 'number' || /^\d+$/.test(String(st.id)))
              ? st.id
              : null
      if (kid != null && kid !== '') {
        this.refineChatSkillId = kid
      }
      if (st.skillMd != null) {
        this.form.skillMd = st.skillMd
      }
      const wf = st.workspaceFiles
      if (wf && wf.length) {
        this.workspaceFlatFiles = wf.map((it) => this.normalizeFileItem(it))
        this.refFiles = []
        this.scriptFiles = []
        this.assetFiles = []
      } else {
        this.workspaceFlatFiles = []
        this.refFiles = (st.refFiles || []).map((it) => this.normalizeFileItem(it))
        this.scriptFiles = (st.scriptFiles || []).map((it) => this.normalizeFileItem(it))
        this.assetFiles = (st.assetFiles || []).map((it) => this.normalizeFileItem(it))
      }
    },
    normalizeFileItem(it) {
      if (!it) return { name: '', path: '', serverPath: '', content: '' }
      return {
        name: it.name || '',
        path: it.path || '',
        serverPath: it.serverPath || '',
        content: it.content != null ? it.content : ''
      }
    },
    scheduleSyncSkillMdToDisk() {
      if (this.createStep !== 1) return
      if (!this.form.name) return
      if (this._skillMdSyncTimer) {
        clearTimeout(this._skillMdSyncTimer)
      }
      this._skillMdSyncTimer = setTimeout(() => {
        this._skillMdSyncTimer = null
        saveSkillWorkspaceSkillMd({ name: this.form.name, content: this.form.skillMd || '' }).catch(
          () => {}
        )
      }, 800)
    },
    _pathSuggestScopeOk() {
      return this.createStep === 1
    },
    submitCreate() {
      this.onNameBlur()
      this.submitting = true
      const isTool = this.form.skillType === 'tool'
      const body = {
        name: this.form.name,
        displayName: this.form.displayName,
        description: this.form.description,
        tags: this.tagsPayload,
        isPublic: this.form.isPublic,
        skillType: this.form.skillType || 'skill',
        modelId: this.form.modelId || null,
        // 工具型无工作空间，不带 files；技能型带 SKILL.md 等文件
        files: isTool ? [] : this.buildSkillFiles()
      }
      if (
        this.refineChatSkillId != null &&
        this.refineChatSkillId !== '' &&
        String(this.refineChatSkillId).trim() !== ''
      ) {
        const nid = Number(this.refineChatSkillId)
        if (!Number.isNaN(nid) && nid > 0) {
          body.draftSkillId = nid
        }
      }
      const icon = (this.form.iconUrl || '').trim()
      if (icon) {
        body.iconUrl = icon
      }
      // 工具型跳过 SKILL.md 同步（无工作空间）
      const preSync = isTool
        ? Promise.resolve()
        : saveSkillWorkspaceSkillMd({ name: this.form.name, content: this.form.skillMd || '' })
      preSync
        .then(() => addSkill(body))
        .then((res) => {
          if (res && res.code === 200) {
            this.$message.success('已创建')
            if (this.agentChatSkillPanelApi) {
              this.agentChatSkillPanelApi.openList()
            } else if (this.fromPartner) {
              this.$router.replace({
                path: skillsPanelBasePath(this.$route),
                query: partnerSettingsNavQuery(this.$route, { section: 'skills' })
              })
            } else {
              this.$router.replace('/skillCenter')
            }
          }
        })
        .catch(() => { /* addSkill 或同步失败由拦截器提示 */ })
        .finally(() => {
          this.submitting = false
        })
    }
  }
}
</script>
<style scoped>
.skill-create--embedded {
  min-height: 0;
  height: 100%;
}
.skill-create {
  /* 覆盖全局 .app-container 的固定 height / margin，贴边铺满主内容区 */
  height: auto;
  min-height: calc(100vh - 50px);
  margin: 0;
  overflow: visible;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  justify-content: flex-start;
  box-sizing: border-box;
  padding: 0;
  width: 100%;
  max-width: 100%;
  background: #fff;
}
.skill-create:not(.skill-create--files) .create-layout {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-create:not(.skill-create--files) .create-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-create:not(.skill-create--files) .form-section--figma-basic {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-create:not(.skill-create--files) .step-body--basic {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}
.skill-create:not(.skill-create--files) .footer-actions--figma {
  flex-shrink: 0;
  position: sticky;
  bottom: 0;
  z-index: 2;
  box-shadow: 0 -6px 16px rgba(15, 23, 42, 0.05);
}
.create-layout {
  width: 100%;
  max-width: 960px;
  margin: 0 auto;
  padding: 0 20px 16px;
  box-sizing: border-box;
}
.create-layout--basic {
  max-width: 880px;
}
.create-panel { width: 100%; }
.create-layout--wide {
  max-width: 1280px;
}
/* 第二步：占满与全局 .app-container 一致的可视高度，让 flex 子项（含 file-workbench）吃到剩余纵向空间 */
.skill-create.skill-create--files {
  height: calc(100vh - 90px);
  max-height: calc(100vh - 90px);
  min-height: calc(100vh - 90px);
  padding-bottom: 12px;
  box-sizing: border-box;
  overflow: hidden;
  /* 步骤条定高，下方 create-layout 吃满剩余视口 */
  display: flex;
  flex-direction: column;
  align-items: stretch;
  flex: 1 0 auto;
}
.skill-create--files .steps-section {
  flex-shrink: 0;
}
.skill-create--files .create-layout {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-create--files .create-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.form-section--files {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
}
.form-section--files .step-body--files {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.skill-step2-action-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px 20px;
  flex-wrap: wrap;
  padding: 16px 20px;
  margin-bottom: 14px;
  box-sizing: border-box;
  background: linear-gradient(145deg, #ecf5ff 0%, #f9fafb 42%, #e8f3ff 100%);
  border: 1px solid rgba(64, 158, 255, 0.35);
  border-radius: 10px;
  box-shadow:
    0 1px 3px rgba(64, 158, 255, 0.08),
    0 0 0 1px rgba(255, 255, 255, 0.6) inset;
}
.skill-step2-action-bar__intro {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: min(100%, 240px);
  flex: 1 1 220px;
}
.skill-step2-action-bar__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--sc-text);
  letter-spacing: 0.02em;
  line-height: 1.3;
}
.skill-step2-action-bar__desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: #606266;
  max-width: 520px;
}
.skill-step2-action-bar__btns {
  display: flex;
  align-items: stretch;
  gap: 12px;
  flex-shrink: 0;
  flex-wrap: wrap;
}
.skill-step2-action-bar__btns ::v-deep .el-button + .el-button {
  margin-left: 0;
}
.skill-step2-action-btn.el-button {
  padding: 11px 22px;
  font-size: 14px;
  font-weight: 600;
  border-radius: 8px;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
}
.skill-step2-action-btn--upload.el-button--primary.is-plain {
  background: #fff;
  border-color: var(--sc-primary);
  color: var(--sc-primary);
}
.skill-step2-action-btn--upload.el-button--primary.is-plain:hover,
.skill-step2-action-btn--upload.el-button--primary.is-plain:focus {
  background: rgba(64, 158, 255, 0.08);
  border-color: var(--sc-primary);
  color: #337ecc;
}
.skill-step2-action-btn--chat.el-button--primary {
  border: none;
  background: linear-gradient(180deg, #53a8ff 0%, var(--sc-primary) 100%);
}
.skill-step2-action-btn--chat.el-button--primary:hover,
.skill-step2-action-btn--chat.el-button--primary:focus {
  background: linear-gradient(180deg, #66b1ff 0%, #337ecc 100%);
}
@media (max-width: 768px) {
  .skill-step2-action-bar {
    flex-direction: column;
    align-items: stretch;
  }
  .skill-step2-action-bar__btns {
    flex-direction: column;
  }
  .skill-step2-action-btn.el-button {
    width: 100%;
    justify-content: center;
  }
}
.form-section--files .footer-actions {
  flex-shrink: 0;
  margin-top: 16px;
  padding-top: 12px;
}
.form-section--files .footer-actions.footer-actions--figma {
  margin-top: 0;
  padding-top: 0;
}
/* ---------- 第二步：文件工作区 ---------- */
.file-workbench {
  display: flex;
  align-items: stretch;
  flex: 1 1 auto;
  min-height: 0;
  border: none;
  border-radius: var(--sc-radius);
  overflow: hidden;
  background: var(--sc-page-tint);
}
.form-section--files .file-workbench {
  gap: 16px;
  background: transparent;
  border-radius: 0;
  overflow: visible;
}
.file-tree-pane {
  width: 280px;
  flex: 0 0 280px;
  min-height: 0;
  border-right: 1px solid var(--sc-border);
  background: var(--sc-surface);
  display: flex;
  flex-direction: column;
  padding: 0 0 10px;
}
.form-section--files .file-tree-pane {
  width: auto;
  flex: 0 0 25%;
  max-width: 320px;
  min-width: 220px;
  padding: 12px 10px 10px;
  border: 1px solid var(--sc-border);
  border-radius: 6px;
  background: #f9fafb;
}
.form-section--files .pane-title {
  padding: 0 4px 10px;
  color: var(--sc-text);
  font-weight: 500;
  font-size: 11px;
}
.pane-title {
  padding: 10px 14px;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: var(--sc-text-secondary);
  flex-shrink: 0;
  border: none;
  outline: none;
  box-shadow: none;
  background: transparent;
}
.file-tree-pane ::v-deep .el-tree {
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
.file-tree-pane ::v-deep .el-tree-node__expand-icon {
  font-size: 11px;
}
.file-tree-pane ::v-deep .el-tree::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.file-tree-pane ::v-deep .el-tree:focus,
.file-tree-pane ::v-deep .el-tree:focus-visible {
  outline: none;
}
.file-tree-pane ::v-deep .el-tree-node__content {
  height: auto;
  min-height: 24px;
  padding-top: 2px;
  padding-bottom: 2px;
}
/* 插槽根：撑满行宽，子级文件名变更时可正常重绘 */
.file-tree-pane ::v-deep .tree-node-slot {
  display: block;
  width: 100%;
  min-width: 0;
  flex: 1;
}
/* 图标 + 名称（根 / 文件 / SKILL.md） */
.file-tree-pane ::v-deep .tree-node-line {
  display: inline-flex;
  align-items: center;
  min-width: 0;
  flex: 1;
  font-size: 11px;
}
.file-tree-pane ::v-deep .tree-node-icon {
  font-size: 13px;
  margin-right: 5px;
  flex-shrink: 0;
  color: #a8abb2;
}
/* 黄色文件夹 */
.file-tree-pane ::v-deep .tree-node-icon.el-icon-folder,
.file-tree-pane ::v-deep .tree-node-icon.el-icon-folder-opened {
  color: #e6a23c;
}
.file-tree-pane ::v-deep .el-tree-node.is-current > .el-tree-node__content .tree-node-icon.el-icon-folder,
.file-tree-pane ::v-deep .el-tree-node.is-current > .el-tree-node__content .tree-node-icon.el-icon-folder-opened {
  color: #c88216;
}
.file-tree-pane ::v-deep .el-tree-node.is-current > .el-tree-node__content .tree-node-icon.el-icon-document {
  color: var(--sc-primary);
}
/* 文件夹节点行内：图标 + 标题 + 右侧上传 */
.file-tree-pane ::v-deep .tree-node-row {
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
.file-tree-pane ::v-deep .tree-node-txt {
  font-size: 11px;
  line-height: 1.35;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  min-width: 0;
}
.file-tree-pane ::v-deep .tree-node-upload-wrap {
  flex-shrink: 0;
  line-height: 1;
  display: flex;
  align-items: center;
}
.file-tree-pane ::v-deep .tree-node-upload-wrap .el-upload { display: inline-block; }
/* 仅图标：与同行的 el-button mini 删除图标同量级（约 22px 区 + 12px glyph） */
.file-tree-pane ::v-deep .tree-upload-btn.tree-upload-btn--icon-only {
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
.file-tree-pane ::v-deep .tree-upload-btn--icon-only:hover {
  background: rgba(64, 158, 255, 0.08);
  border-color: #79bbff;
  color: #337ecc;
}
.file-tree-pane ::v-deep .tree-upload-btn--icon-only:active {
  background: rgba(64, 158, 255, 0.12);
}
.file-tree-pane ::v-deep .tree-upload-ico {
  font-size: 10px;
  line-height: 1;
}
.file-tree-pane ::v-deep .tree-node-icon--folder.el-icon-folder,
.file-tree-pane ::v-deep .tree-node-icon--folder.el-icon-folder-opened {
  color: #e6a23c;
}
/* 文件行删除：默认隐藏，悬停该行时再显示（整行在 .el-tree-node__content 上） */
.file-tree-pane ::v-deep .tree-node-file-row .tree-node-del-btn {
  flex-shrink: 0;
  padding: 0 2px 0 4px;
  color: #f56c6c;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.2s ease, color 0.15s ease;
}
.file-tree-pane ::v-deep .el-tree-node__content:hover .tree-node-file-row .tree-node-del-btn {
  opacity: 1;
  pointer-events: auto;
}
.file-tree-pane ::v-deep .el-tree-node__content:hover .tree-node-file-row .tree-node-del-btn:hover {
  color: #f78989;
}
.file-editor-pane {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 0;
  background: var(--sc-surface);
  border: none;
  outline: none;
  box-shadow: none;
}
.form-section--files .file-editor-pane {
  border: 1px solid var(--sc-border);
  border-radius: 6px;
  overflow: hidden;
}
/* 第二步：限制编辑列高度，避免子块被内容撑开导致预览无法出现滚动条 */
.form-section--files .file-editor-pane {
  overflow: hidden;
}
.form-section--files .file-editor-pane > .editor-toolbar {
  flex-shrink: 0;
}
.form-section--files .file-editor-pane:focus,
.form-section--files .file-editor-pane:focus-within {
  outline: none;
}
.editor-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  gap: 8px;
  flex-wrap: wrap;
}
.editor-toolbar-start {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex: 0 0 auto;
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
  color: var(--sc-text);
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
/* 文件编写步骤：文件名与操作区同一块画板，弱标签化 */
.form-section--files .editor-file-pill {
  padding: 4px 10px;
  background: var(--sc-canvas);
  border-radius: 6px;
  font-size: 13px;
}
.form-section--files .editor-toolbar > .editor-file-pill.text-cut {
  flex: 1 1 auto;
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.form-section--files .editor-file-pill .el-icon-document {
  color: var(--sc-text-secondary);
}
.editor-file-pill.text-cut {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  flex-shrink: 0;
}
/* SKILL.md：外层包一层供路径补全列表绝对定位 */
.form-section--files .skill-md-editor-wrap {
  position: relative;
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  margin: 4px 12px 0 12px;
}
.form-section--files .skill-md-editor-wrap .skill-md-input {
  flex: 1 1 0;
  min-height: 0;
  margin: 0;
}
/* SKILL.md 在第二步内与预览区共撑满右侧编辑区；略缩进、浅底、无边框 */
.form-section--files .skill-md-input {
  flex: 1 1 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.form-section--files .md-path-suggest {
  position: absolute;
  z-index: 20;
  left: 0;
  right: 0;
  bottom: 0;
  /* 父级 flex 下 42% 有时为 0，导致“有状态但完全看不见” */
  max-height: min(42vh, 240px);
  min-height: 60px;
  margin: 0 2px 2px;
  padding: 4px 0;
  list-style: none;
  background: #fff;
  border: 1px solid var(--sc-border, #e4e7ed);
  border-radius: var(--sc-radius, 6px);
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.1);
  overflow-y: auto;
  scrollbar-width: none;
  -ms-overflow-style: none;
  font-size: 12px;
  line-height: 1.4;
}
.form-section--files .md-path-suggest::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.form-section--files .md-path-suggest li {
  padding: 6px 10px;
  margin: 0 4px;
  border-radius: 4px;
  cursor: pointer;
  color: var(--sc-text, #303133);
  word-break: break-all;
}
.form-section--files .md-path-suggest li:hover,
.form-section--files .md-path-suggest li.is-active {
  background: #ecf5ff;
  color: #409eff;
}
.form-section--files .md-path-suggest__path {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
}
.form-section--files .skill-md-input ::v-deep .el-textarea {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: none;
  box-shadow: none;
  background: transparent;
}
.form-section--files .skill-md-input ::v-deep .el-textarea__inner {
  flex: 1 1 auto;
  min-height: 120px !important;
  height: 100% !important;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 13px;
  resize: none;
  box-sizing: border-box;
  padding: 12px 14px;
  border: none !important;
  background: var(--sc-canvas);
  color: var(--sc-text);
  border-radius: var(--sc-radius);
  box-shadow: none !important;
}
.form-section--files .skill-md-input ::v-deep .el-textarea__inner:hover,
.form-section--files .skill-md-input ::v-deep .el-textarea__inner:focus {
  border: none !important;
  box-shadow: none !important;
  outline: none;
  background: var(--sc-canvas-hover);
}
.form-section--files .md-preview {
  /* flex-basis:0 才能在本列剩余高度内收缩并出现垂直滚动，勿用 1 1 auto 随内容撑高父级 */
  flex: 1 1 0;
  min-height: 0;
  margin: 4px 12px 0 12px;
  padding: 12px 16px 16px;
  overflow-x: auto;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  line-height: 1.6;
  font-size: 14px;
  color: var(--sc-text);
  background: var(--sc-canvas);
  border: none;
  border-radius: var(--sc-radius);
  box-sizing: border-box;
  /* 隐藏滚动条，仍可用滚轮/触控滑动 */
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.form-section--files .md-preview::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.form-section--files .md-preview ::v-deep h1 { font-size: 1.4em; margin: 0.6em 0; }
.form-section--files .md-preview ::v-deep h2 { font-size: 1.2em; margin: 0.5em 0; }
.form-section--files .md-preview ::v-deep pre {
  background: var(--sc-border);
  padding: 8px;
  border-radius: 6px;
  overflow: auto;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.form-section--files .md-preview ::v-deep pre::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.form-section--files .md-preview ::v-deep code { background: var(--sc-border); padding: 0 4px; border-radius: 4px; }
.file-hint {
  margin: 10px 12px 0;
  flex-shrink: 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--sc-text-secondary);
}
.file-hint code {
  background: var(--sc-canvas);
  padding: 0 4px;
  border-radius: 3px;
  font-size: 12px;
}
.file-empty {
  flex: 1 1 auto;
  min-height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--sc-text-secondary);
  font-size: 13px;
}
.form-section--files .file-editor-pane .mono {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  margin: 4px 12px 0 12px;
}
.form-section--files .file-editor-pane .mono ::v-deep .el-textarea {
  flex: 1;
  min-height: 0;
  border: none;
  box-shadow: none;
  background: transparent;
}
.form-section--files .file-editor-pane .mono ::v-deep .el-textarea__inner {
  min-height: 120px !important;
  height: 100% !important;
  resize: none;
  box-sizing: border-box;
  padding: 12px 14px;
  border: none !important;
  border-radius: var(--sc-radius);
  background: var(--sc-canvas);
  color: var(--sc-text);
  box-shadow: none !important;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.form-section--files .file-editor-pane .mono ::v-deep .el-textarea__inner::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.form-section--files .file-editor-pane .mono ::v-deep .el-textarea__inner:focus,
.form-section--files .file-editor-pane .mono ::v-deep .el-textarea__inner:hover {
  background: var(--sc-canvas-hover);
  box-shadow: none !important;
}
.step-body--files { min-height: 0; }
.step-body--basic {
  padding: 8px 0 0;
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
.create-form-block__item--type {
  margin-bottom: 0;
}
.create-type-radio ::v-deep .el-radio.is-bordered {
  min-width: 96px;
  margin-right: 12px;
  text-align: center;
}
.create-type-radio ::v-deep .el-radio.is-bordered + .el-radio.is-bordered {
  margin-left: 0;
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
  font-size: 12px;
  color: #606266;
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
.skill-tag-editor__add:hover,
.skill-tag-editor__add:focus {
  color: #409eff;
  border-color: #409eff;
  background: #f5f9ff;
}
.skill-model-selected-desc {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #909399;
}
/* ---------- Figma Make：步骤条 ---------- */
.steps-section.steps-section--figma {
  display: block;
  width: 100%;
  box-sizing: border-box;
  padding: 16px 20px;
  margin: 0;
  background: #f9fafb;
  border: solid var(--sc-border-outer);
  border-width: 0 0 1px;
  box-shadow: none;
  flex-shrink: 0;
}
.steps-figma-inner {
  display: flex;
  align-items: center;
  max-width: 880px;
  margin: 0 auto;
}
.steps-figma-item {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.steps-figma-circle {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  box-sizing: border-box;
  flex-shrink: 0;
}
.steps-figma-circle--current {
  background: #409eff;
  color: #fff;
  border: 2px solid #409eff;
}
.steps-figma-circle--done {
  background: #fff;
  color: #409eff;
  border: 2px solid #409eff;
}
.steps-figma-circle--done .el-icon-check {
  font-size: 14px;
  font-weight: 700;
}
.steps-figma-circle--todo {
  background: #fff;
  color: #c0c4cc;
  border: 2px solid #dcdfe6;
}
.steps-figma-text {
  font-size: 14px;
  color: #606266;
}
.steps-figma-text.is-em {
  color: var(--sc-text);
  font-weight: 500;
}
.steps-figma-text.is-muted {
  color: #c0c4cc;
}
.steps-figma-connector {
  flex: 1;
  height: 1px;
  margin: 0 28px;
  background: #dcdfe6;
  min-width: 24px;
}
.steps-figma-connector.is-active {
  background: #409eff;
}
/* ---------- 表单区：白底卡片区 ---------- */
.form-section {
  padding: 28px 32px 8px;
  background: var(--sc-surface);
  border-radius: var(--sc-radius-card);
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.04);
}
.form-section.form-section--figma-basic {
  padding: 0;
  margin-top: 12px;
  background: #fff;
  border: 1px solid var(--sc-border-outer);
  border-radius: var(--sc-radius-card);
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.04);
  overflow: hidden;
}
.form-section.form-section--files {
  padding: 16px 20px 8px;
  border: none !important;
  box-shadow: none !important;
  border-radius: 0;
  background: transparent;
  outline: none;
}
.form-block-title {
  margin: 0 0 8px;
  font-size: 17px;
  font-weight: 600;
  color: var(--sc-text);
}
.form-block-desc {
  margin: 0 0 20px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--sc-text-secondary);
  max-width: 52em;
}
.step-body { min-height: 120px; }
.footer-actions {
  margin-top: 24px;
  padding-top: 8px;
  text-align: right;
}
.footer-actions.footer-actions--figma {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  margin-top: 0;
  padding: 10px 20px;
  min-height: 56px;
  box-sizing: border-box;
  background: #fff;
  border-top: 1px solid var(--sc-border-outer);
}
.footer-actions .footer-btn {
  min-width: 88px;
}
.footer-actions .el-button + .el-button { margin-left: 12px; }
.editor-mode-segmented {
  padding: 4px;
  background: #f4f5f7;
  border-radius: 6px;
  border: 1px solid var(--sc-border);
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
.m-b { margin-bottom: 12px; }
.hint { font-size: 12px; color: var(--sc-text-secondary); }
/* 上传区与 ImageUpload 自带 tip 左右排列 */
.icon-uploader ::v-deep .component-upload-image {
  display: flex;
  flex-direction: row;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.icon-uploader ::v-deep .component-upload-image .el-upload__tip {
  margin-top: 0;
  margin-bottom: 0;
  flex: 1 1 220px;
  min-width: 180px;
  max-width: 420px;
  line-height: 1.5;
}
.icon-uploader ::v-deep .el-upload--picture-card {
  width: 80px;
  height: 80px;
  line-height: 78px;
}
.icon-uploader ::v-deep .el-upload-list--picture-card .el-upload-list__item {
  width: 80px;
  height: 80px;
}
.mono ::v-deep textarea { font-family: Consolas, monospace; font-size: 13px; }
@media (max-width: 768px) {
  .create-layout,
  .create-layout--basic {
    padding: 0 12px 12px;
  }
  .create-form-block {
    padding: 14px 14px 4px;
  }
  .create-form-block__row {
    flex-direction: column;
    gap: 0;
  }
  .create-form-block__head {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }
  .create-form-extras {
    gap: 20px;
  }
  .icon-uploader ::v-deep .component-upload-image {
    flex-direction: column;
    align-items: flex-start;
  }
  .icon-uploader ::v-deep .component-upload-image .el-upload__tip {
    flex: 1 1 auto;
    max-width: 100%;
  }
  .steps-section.steps-section--figma {
    padding: 16px 16px;
  }
  .steps-figma-inner {
    flex-wrap: wrap;
    gap: 8px;
  }
  .steps-figma-connector {
    margin: 0 12px;
    min-width: 12px;
  }
  .form-section { padding: 20px 18px 8px; }
  .form-section.form-section--figma-basic {
    margin-top: 8px;
  }
  .form-section.form-section--files {
    padding: 12px 12px 8px;
    border: none !important;
    box-shadow: none !important;
    border-radius: 0;
    background: transparent;
  }
  .form-section--files .file-workbench {
    flex-direction: column;
  }
  .create-tree-mobile-btn {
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
  .form-section--files .file-tree-pane {
    display: none;
    width: 100%;
    flex: none;
    max-width: none;
    min-width: 0;
    margin-bottom: 8px;
  }
  .form-section--files .file-workbench--tree-open .file-tree-pane {
    display: flex;
  }
  .form-section--files .file-editor-pane {
    min-height: 45vh;
  }
}

.create-tree-mobile-btn {
  display: none;
}
</style>
<style lang="scss">
.skill-model-select-popper {
  .el-select-dropdown__item {
    height: auto;
    min-height: 34px;
    line-height: 1.4;
    padding-top: 8px;
    padding-bottom: 8px;
  }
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
/* Figma Make UploadSkillDialog.tsx 布局/色值对齐（Tailwind 语义 → 若依主色 #409eff） */
.skill-zip-import-dialog {
  border-radius: 12px;
  overflow: hidden;
  box-shadow:
    0 25px 50px -12px rgba(0, 0, 0, 0.22),
    0 0 0 1px rgba(0, 0, 0, 0.04);

  .el-dialog__header {
    padding: 0;
    border-bottom: 1px solid #e5e7eb;
  }

  .el-dialog__title {
    width: 100%;
  }

  .el-dialog__body {
    padding: 0;
    color: inherit;
  }

  .el-dialog__footer {
    padding: 0;
  }
}

.zip-dialog-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 22px 24px 18px;
}

.zip-dialog-title-text {
  font-size: 18px;
  font-weight: 600;
  color: #111827;
  line-height: 1.3;
}

.zip-dialog-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  margin: 0;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #9ca3af;
  cursor: pointer;
  transition: color 0.15s ease, background 0.15s ease;
}

.zip-dialog-close:hover {
  color: #4b5563;
  background: #f3f4f6;
}

.zip-dialog-close .el-icon-close {
  font-size: 18px;
}

.zip-dialog-body {
  padding: 24px;
}

.zip-dialog-file-input {
  position: fixed;
  left: -9999px;
  top: 0;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.zip-drop-zone {
  border: 2px dashed #d1d5db;
  border-radius: 8px;
  padding: 32px 24px;
  text-align: center;
  transition:
    border-color 0.18s ease,
    background-color 0.18s ease;

  &:hover {
    border-color: #9ca3af;
  }

  &.is-dragging {
    border-color: #409eff;
    background: #ecf5ff;
  }
}

.zip-drop-empty__ico {
  display: block;
  margin: 0 auto 12px;
  font-size: 48px;
  line-height: 1;
  color: #9ca3af;
}

.zip-drop-empty__title {
  margin: 0 0 4px;
  font-size: 15px;
  font-weight: 500;
  color: #374151;
}

.zip-drop-empty__sub {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.5;
  color: #6b7280;
}

.zip-file-picked__ico {
  display: block;
  margin: 0 auto 12px;
  font-size: 48px;
  line-height: 1;
  color: #409eff;
}

.zip-file-picked__name {
  margin: 0 0 4px;
  font-size: 15px;
  font-weight: 500;
  color: #111827;
  word-break: break-all;
}

.zip-file-picked__size {
  margin: 0 0 12px;
  font-size: 13px;
  color: #6b7280;
}

.zip-import-err {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 16px;
  padding: 12px;
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.5;
  color: #dc2626;
  background: #fef2f2;
}

.zip-import-err .el-icon-warning-outline {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 16px;
}

.zip-import-tip-box {
  margin-top: 24px;
  padding: 16px;
  border-radius: 8px;
  background: #f9fafb;
}

.zip-import-tip-box__txt {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: #4b5563;
}

.zip-dialog-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  width: 100%;
  padding: 18px 24px;
  box-sizing: border-box;
  background: #f9fafb;
  border-top: 1px solid #e5e7eb;
}

/* 一键生成 loading：实心主按钮 + 最小宽度，避免秒数跳动导致布局抖动 */
.zip-dialog-footer .zip-footer-btn-generate.is-loading {
  min-width: 148px;
}
</style>

<style>
/* append-to-body 弹窗不受 scoped 影响，单独块样式 */
.skill-regenerate-chat-dialog .el-dialog__header {
  padding: 14px 20px;
  border-bottom: 1px solid #ebeef5;
  box-sizing: border-box;
}
.skill-regenerate-chat-dialog .el-dialog__title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  line-height: 1.35;
}
.skill-regenerate-chat-dialog .el-dialog__body {
  padding: 16px 20px;
}
.skill-regenerate-chat-dialog .el-dialog__footer {
  padding: 12px 20px 16px;
  border-top: 1px solid #ebeef5;
}
.regenerate-chat-toolbar {
  display: flex;
  justify-content: flex-end;
  margin: -4px 0 10px;
}
.regenerate-chat-clear {
  flex-shrink: 0;
  padding: 4px 8px !important;
  font-size: 13px;
}
.regenerate-chat-hint {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.6;
  color: #606266;
}
.regenerate-chat-messages {
  height: 280px;
  overflow-x: hidden;
  overflow-y: auto;
  padding: 10px 12px;
  margin-bottom: 12px;
  border-radius: 8px;
  background: #f5f7fa;
  border: 1px solid #ebeef5;
  box-sizing: border-box;
  scrollbar-width: none;
  -ms-overflow-style: none;
}
.regenerate-chat-messages::-webkit-scrollbar {
  width: 0;
  height: 0;
}
.regenerate-chat-empty {
  font-size: 13px;
  color: #909399;
  text-align: center;
  padding: 24px 8px;
  min-height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: center;
}
.regenerate-chat-msg {
  margin-bottom: 12px;
}
.regenerate-chat-msg:last-child {
  margin-bottom: 0;
}
.regenerate-chat-msg-role {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: #909399;
  margin-bottom: 4px;
}
.regenerate-chat-msg-body {
  font-size: 13px;
  line-height: 1.55;
  color: #303133;
  white-space: pre-wrap;
  word-break: break-word;
}
.regenerate-chat-msg--assistant .regenerate-chat-msg-body {
  color: #409eff;
}
.regenerate-chat-input {
  margin-top: 4px;
}
.regenerate-chat-footer {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}
</style>
