package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.wanji.common.core.domain.BaseEntity;
import com.wanji.know.constant.DocumentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 文档表
 */
@EqualsAndHashCode(callSuper = false)
@Schema(description = "AI 文档表")
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName(value = "ai_documents", autoResultMap = true)
public class AiDocuments extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 文档 ID
     */
    @TableId(value = "id", type = IdType.AUTO)
    @Schema(description = "文档 ID")
    private Long id;

    /**
     * 所属知识库ID（必须为 level=2）
     */
    @TableField(value = "knowledge_id")
    @Schema(description = "所属知识库ID（必须为 level=2）")
    @NotNull(message = "知识库 ID不能为空")
    private Long knowledgeId;

    /**
     * 查询用：选中 1 级父级时展开为其下所有 2 级子库 id（非持久化字段，仅列表查询使用）。
     * 为空时按 knowledgeId 单库查询。
     */
    @TableField(exist = false)
    @Schema(description = "查询用知识库ID集合（选中父级时展开为子库，非持久化）")
    private List<Long> knowledgeIds;

    /**
     * 文档标题
     */
    @TableField(value = "title")
    @Schema(description = "文档标题")
    @NotBlank(message = "文档标题不能为空")
    private String title;

    /**
     * 文档类型：text=纯文本，pdf=PDF文件
     */
    @TableField(value = "doc_type")
    @Schema(description = "文档类型：text=纯文本，pdf=PDF文件,doc=doc文档，docx=docx文档")
    @NotBlank(message = "文档类型不能为空")
    private String docType;

    /**
     * 原始文件存储路径（如 OSS/S3）
     */
    @TableField(value = "file_path")
    @Schema(description = "原始文件存储路径（如 OSS/S3）")
    private String filePath;


    /**
     * pdf 转 html后的路径
     */
    @TableField(value = "html_path")
    @Schema(description = "pdf 转 html后的路径")
    private String htmlPath;

    /**
     * 预览子流程状态：见 {@link com.wanji.know.constant.PreviewDocumentStatus}
     */
    @TableField(value = "preview_status")
    @Schema(description = "预览子流程状态：none/pending/success/failed")
    private String previewStatus;

    /**
     * 预览失败原因摘要（成功时为空）
     */
    @TableField(value = "preview_error")
    @Schema(description = "预览失败原因摘要")
    private String previewError;

    /**
     * 是否在本次处理中同步等待 HTML 预览（如重新上传生成审核快照），避免快照中缺少 htmlPath。
     * 非表字段。
     */
    @TableField(exist = false)
    private Boolean synchronousHtmlPreview;

    /**
     * PDF总页数；text 类型可为1或NULL
     */
    @TableField(value = "total_pages")
    @Schema(description = "文档总页数；text 类型可为1,")
    private Integer totalPages;

    /**
     * 主文件大小（单位：字节），用于统计与限流
     */
    @TableField(value = "file_size")
    @Schema(description = "主文件大小（单位：字节），用于统计与限流")
    private Long fileSize;

    /**
     * 附件列表
     */
    @TableField(value = "attachments")
    @Schema(description = "附件列表")
    private String attachments;

    /**
     * 文档状态：见
     * {@link DocumentStatus}
     */
    @TableField(value = "`status`")
    @Schema(description = "文档状态: 见DocumentStatus枚举")
    private String status;


    /**
     * 文档处理错误信息
     */
    @TableField(value = "process_error")
    @Schema(description = "文档处理错误信息")
    private String processError;

    /**
     * 已自动重试次数（0=未重试）。仅调度器递增；手动重新处理时复位为 0。
     */
    @TableField(value = "process_retry_count")
    @Schema(description = "已自动重试次数（0=未重试）")
    private Integer processRetryCount;

    /**
     * 下次允许自动重试的时间（退避到期点）。调度器仅在 next_retry_at<=now 时领取重试。
     */
    @TableField(value = "next_retry_at")
    @Schema(description = "下次允许自动重试的时间")
    private java.util.Date nextRetryAt;

    /**
     * 该失败是否可自动重试：1=瞬时类可自动重试；0=确定类，终态仅可手动重新处理。
     */
    @TableField(value = "retryable")
    @Schema(description = "该失败是否可自动重试：1=可，0=确定类终态")
    private Integer retryable;

    /**
     * 登记该批时是否需审核（调度器跨 Pod 执行，审计决策无法复用请求线程安全上下文，须落库）。
     * true=处理完成后进 PENDING；false=免审直接 ENABLED。
     */
    @TableField(value = "need_audit")
    @Schema(description = "处理完成后是否需审核（1=进待审核，0=免审直接启用）")
    private Boolean needAudit;


    /**
     * 带格式的文本内容（如HTML、Markdown等）
     */
    @TableField(exist = false)
    @Schema(description = "带格式的文本内容（如HTML、Markdown等）")
    private String contentFormatted;


    /**
     * 纯文本内容（无格式，用于搜索和embedding）
     */
    @TableField(exist = false)
    @Schema(description = "纯文本内容（无格式，用于搜索和embedding）")
    private String contentPlain;

    /**
     * 当前用户提交的待审核操作类型（edit/delete），仅列表接口按需填充，仅申请人可见
     */
    @TableField(exist = false)
    @Schema(description = "我提交的待审核操作：edit=编辑申请，delete=删除申请")
    private String myPendingAuditOperation;

    /**
     * 是否存在待审核记录（任一操作类型），有则禁止编辑/删除，确保一文档仅一条待审核记录
     */
    @TableField(exist = false)
    @Schema(description = "是否存在待审核记录")
    private Boolean hasPendingAudit;

    /**
     * 文档标签列表
     */
    @Schema(description = "文档标签列表")
    @TableField(value = "tags", typeHandler = JacksonTypeHandler.class)
    private List<String> tags;


    /**
     * 逻辑删除字段：deleted_at（时间戳，单位：毫秒）
     * - 未删除：0
     * - 已删除：当前时间戳（如 UNIX_TIMESTAMP() * 1000）
     */
    @TableLogic(value = "0", delval = "UNIX_TIMESTAMP(NOW(3)) * 1000")
    @TableField(value = "deleted")
    @Schema(description = "逻辑删除标志：0=未删除，1=已删除")
    private Long deleted;


    @Version
    @Schema(description = "版本号")
    private Integer version;

    /**
     * 创建人昵称（列表展示用，非数据库字段；由 service 按 createBy 批量回填）
     */
    @TableField(exist = false)
    @Schema(description = "创建人昵称")
    private String createByName;


    public void setTags(List<String> tags) {
        this.tags = tags.stream().map(String::trim).filter(k -> !k.isEmpty()).distinct().toList();
    }
}