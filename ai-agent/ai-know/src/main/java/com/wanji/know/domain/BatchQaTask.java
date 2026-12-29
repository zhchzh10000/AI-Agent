package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 批量评测任务母本 batch_qa_task
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("batch_qa_task")
public class BatchQaTask extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    @TableField("agent_id")
    private Long agentId;

    @TableField("agent_unique_key")
    private String agentUniqueKey;

    @TableField("knowledge_ids_json")
    private String knowledgeIdsJson;

    @TableField("enable_web_search")
    private Integer enableWebSearch;

    @TableField("model_ids_json")
    private String modelIdsJson;

    @TableField("questions_json")
    private String questionsJson;

    @TableField("question_count")
    private Integer questionCount;

    private String status;

    @TableLogic(value = "0", delval = "1")
    @TableField("del_flag")
    private String delFlag;
}
