package com.classfit.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.AdminKnowledgeDTO;
import com.classfit.dto.AdminKnowledgeDTO.KnowledgeCreateRequest;
import com.classfit.dto.AdminKnowledgeDTO.KnowledgeEditRequest;
import com.classfit.dto.AdminKnowledgeDTO.Query;
import com.classfit.entity.KnowledgeDoc;
import com.classfit.entity.OperationLog;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.KnowledgeChunkMapper;
import com.classfit.mapper.KnowledgeMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.vo.AdminKnowledgeVO.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminKnowledgeService {
    private final KnowledgeMapper docs;
    private final KnowledgeChunkMapper chunks;
    private final KnowledgeVectors vectors;
    private final OperationLogMapper operationLogs;
    private final Clock clock;

    public PageResult<KnowledgeRow> page(Query query) {
        String keyword = query.getKeyword();
        String pattern = keyword == null || keyword.isBlank() ? null
                : "%" + keyword.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return PageUtil.toPageResult(docs.list(new Page<>(query.getPage(), query.getPageSize()), query, pattern));
    }

    @Transactional
    public KnowledgeCreated create(KnowledgeCreateRequest request, String requestPath) {
        KnowledgeDoc doc = new KnowledgeDoc();
        doc.setTitle(requiredText(request.title(), "标题"));
        doc.setCategory(text(request.category()));
        doc.setSummary(text(request.summary()));
        doc.setContent(docBody(request.content()));
        doc.setSource(text(request.source()));
        doc.setTags(joinTags(request.tags()));
        doc.setChunkCount(0);
        doc.setPublishStatus(0);
        doc.setIndexStatus(0);
        doc.setIndexTaskId(UUID.randomUUID().toString());
        doc.setPublishAfterIndex(Integer.valueOf(1).equals(request.publishStatus()));
        doc.setCreateBy(BaseContext.getUserId());
        doc.setUpdateBy(BaseContext.getUserId());
        try {
            docs.insert(doc);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(1003, "知识文档标题已存在");
        }
        audit("KNOWLEDGE_CREATE", doc.getId(), "新建知识文档", requestPath, "POST");
        return new KnowledgeCreated(doc.getId().toString(), 0, 0, 0, doc.getIndexTaskId());
    }

    @Transactional
    public KnowledgeEdited edit(KnowledgeEditRequest request) {
        KnowledgeDoc doc = requireLocked(parseId(request.id()));
        String content = request.content() == null ? null : docBody(request.content());
        boolean reindexed = content != null && !content.equals(doc.getContent());
        var update = updateFor(doc.getId())
                .set(request.title() != null, KnowledgeDoc::getTitle,
                        request.title() == null ? null : requiredText(request.title(), "标题"))
                .set(request.category() != null, KnowledgeDoc::getCategory, text(request.category()))
                .set(request.summary() != null, KnowledgeDoc::getSummary, text(request.summary()))
                .set(request.source() != null, KnowledgeDoc::getSource, text(request.source()))
                .set(request.tags() != null, KnowledgeDoc::getTags, joinTags(request.tags()));
        if (reindexed) {
            var keys = chunks.activeVectorKeys(doc.getId());
            chunks.retire(doc.getId());
            vectors.removeAfterCommit(keys);
            resetTask(update, 0, UUID.randomUUID().toString())
                    .set(KnowledgeDoc::getContent, content)
                    .set(KnowledgeDoc::getChunkCount, 0);
        }
        try {
            docs.update(null, update);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(1003, "知识文档标题已存在");
        }
        audit("KNOWLEDGE_UPDATE", doc.getId(), reindexed ? "编辑正文并重新索引" : "编辑文档信息",
                "/admin/knowledge", "PUT");
        return new KnowledgeEdited(doc.getId().toString(), doc.getPublishStatus(), reindexed ? 0 : doc.getIndexStatus(),
                reindexed ? 0 : doc.getChunkCount(), reindexed);
    }

    @Transactional
    public KnowledgePublished changeStatus(AdminKnowledgeDTO.KnowledgePublishRequest request) {
        KnowledgeDoc doc = requireLocked(parseId(request.id()));
        boolean publish = request.publishStatus() == 1;
        if (publish && doc.getIndexStatus() != 2) {
            throw new BusinessException(1003, "文档尚未完成向量索引，请待索引成功后再发布");
        }
        LocalDateTime publishTime = doc.getPublishTime();
        if (publish && doc.getPublishStatus() == 0) {
            publishTime = LocalDateTime.now(clock);
        }
        docs.update(null, updateFor(doc.getId()).set(KnowledgeDoc::getPublishStatus, request.publishStatus())
                .set(KnowledgeDoc::getPublishTime, publishTime).set(KnowledgeDoc::getPublishAfterIndex, false));
        audit("KNOWLEDGE_STATUS", doc.getId(), (publish ? "发布" : "下架") + "。原因：" + text(request.reason()),
                "/admin/knowledge/status", "PUT");
        return new KnowledgePublished(doc.getId().toString(), request.publishStatus(), doc.getIndexStatus(), publishTime, publish);
    }

    @Transactional
    public KnowledgeRetry retry(long id) {
        KnowledgeDoc doc = requireLocked(id);
        if (doc.getIndexStatus() == 1) {
            throw new BusinessException(1208, "文档正在建立索引中，请勿重复提交");
        }
        if (doc.getIndexStatus() == 2) {
            throw new BusinessException(1203, "文档已完成索引，无需重试");
        }
        String taskId = UUID.randomUUID().toString();
        docs.update(null, resetTask(updateFor(id).in(KnowledgeDoc::getIndexStatus, List.of(0, 3)), 1, taskId));
        audit("KNOWLEDGE_RETRY_INDEX", id, "重新投递向量索引", "/admin/knowledge/" + id + "/retry-index", "POST");
        return new KnowledgeRetry(Long.toString(id), doc.getPublishStatus(), 1, "", taskId);
    }

    private static long parseId(String id) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            throw new BusinessException(1003, "知识文档 ID 格式不正确");
        }
    }

    private KnowledgeDoc requireLocked(long id) {
        KnowledgeDoc doc = docs.selectOne(Wrappers.<KnowledgeDoc>lambdaQuery().eq(KnowledgeDoc::getId, id)
                .last("FOR UPDATE"));
        if (doc == null) {
            throw new BusinessException(1003, "知识文档不存在");
        }
        return doc;
    }

    private LambdaUpdateWrapper<KnowledgeDoc> updateFor(long id) {
        return Wrappers.<KnowledgeDoc>lambdaUpdate().eq(KnowledgeDoc::getId, id)
                .set(KnowledgeDoc::getUpdateBy, BaseContext.getUserId());
    }

    private LambdaUpdateWrapper<KnowledgeDoc> resetTask(LambdaUpdateWrapper<KnowledgeDoc> update, int status, String taskId) {
        return update.set(KnowledgeDoc::getIndexStatus, status).set(KnowledgeDoc::getIndexFailReason, "")
                .set(KnowledgeDoc::getIndexTaskId, taskId).set(KnowledgeDoc::getIndexLeaseToken, null)
                .set(KnowledgeDoc::getIndexLeaseUntil, null);
    }

    private void audit(String action, long id, String detail, String path, String method) {
        operationLogs.insert(OperationLog.builder().operatorId(BaseContext.getUserId()).operatorRole(2)
                .operatorName("admin").targetType("knowledge_doc").targetId(id).action(action)
                .detail(detail).requestPath(path).requestMethod(method).createTime(LocalDateTime.now(clock)).build());
    }

    private static String joinTags(List<String> tags) {
        if (tags == null) {
            return "";
        }
        if (tags.stream().anyMatch(tag -> tag.contains(","))) {
            throw new BusinessException(1003, "单个标签不能包含逗号");
        }
        String value = String.join(",", tags.stream().map(String::strip).toList());
        if (value.codePointCount(0, value.length()) > 255) {
            throw new BusinessException(1003, "合并后的标签不能超过 255 字符");
        }
        return value;
    }

    private static String docBody(String value) {
        if (value.isBlank()) {
            throw new BusinessException(1003, "正文不能为空");
        }
        return value;
    }

    private static String requiredText(String value, String label) {
        if (value.isBlank()) {
            throw new BusinessException(1003, label + "不能为空");
        }
        return value.strip();
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }
}
