package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("knowledge_doc")
public class KnowledgeDoc {
    private Long id;
    private String title;
    private String category;
    private String summary;
    private String content;
    private String source;
    private String tags;
    private Integer chunkCount;
    private Integer publishStatus;
    private Integer indexStatus;
    private String indexFailReason;
    private LocalDateTime publishTime;
    private Long createBy;
    private Long updateBy;
    private Integer deleted;
    private LocalDateTime createTime;
    private Boolean publishAfterIndex;
    private String indexTaskId;
    private String indexLeaseToken;
    private LocalDateTime indexLeaseUntil;
}
