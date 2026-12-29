package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 聊天附件对象 ai_chat_attachment
 *
 * @author wanji
 * @date 2026-02-03
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_attachment")
public class AiChatAttachment extends BaseEntity {

    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 会话ID
     */
    @TableField(value = "session_id")
    private Long sessionId;

    /**
     * 关联的消息ID（可为空，表示会话级附件）
     */
    @TableField(value = "message_id")
    private Long messageId;

    /**
     * 文件名称
     */
    @TableField(value = "file_name")
    private String fileName;

    /**
     * 文件存储路径
     */
    @TableField(value = "file_path")
    private String filePath;

    /**
     * 文件类型：pdf, doc, docx, ppt, pptx, jpg, png等
     */
    @TableField(value = "file_type")
    private String fileType;

    /**
     * 文件大小（字节）
     */
    @TableField(value = "file_size")
    private Long fileSize;

    /**
     * 解析后的文本内容
     */
    @TableField(value = "content_text")
    private String contentText;

    /**
     * 内容摘要
     */
    @TableField(value = "content_summary")
    private String contentSummary;

    /**
     * 解析状态：pending, processing, success, failed, skipped（工作模式图片主动跳过 OCR）
     */
    @TableField(value = "parse_status")
    private String parseStatus; // pending, processing, success, failed, skipped

    /**
     * 解析错误信息
     */
    @TableField(value = "parse_error")
    private String parseError;

    /**
     * 解析进度 0-100，用于前端与上传一致的进度展示
     */
    @TableField(value = "parse_progress")
    private Integer parseProgress;
}
