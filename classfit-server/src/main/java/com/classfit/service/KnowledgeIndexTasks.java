package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.classfit.entity.KnowledgeDoc;
import com.classfit.mapper.KnowledgeChunkMapper;
import com.classfit.mapper.KnowledgeChunkMapper.Chunk;
import com.classfit.mapper.KnowledgeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeIndexTasks {
    private static final int LEASE_MINUTES = 5;
    public static final int BATCH_SIZE = 24;

    private final KnowledgeMapper docs;
    private final KnowledgeChunkMapper chunks;
    private final KnowledgeVectors vectors;
    private final Clock clock;

    public record Task(long docId, String token, String content) {}

    @Transactional
    public Task claim() {
        LocalDateTime now = LocalDateTime.now(clock);
        KnowledgeDoc doc = docs.nextTask(now);
        if (doc == null) {
            return null;
        }
        String token = UUID.randomUUID().toString();
        docs.update(null, Wrappers.<KnowledgeDoc>lambdaUpdate().eq(KnowledgeDoc::getId, doc.getId())
                .set(KnowledgeDoc::getIndexStatus, 1).set(KnowledgeDoc::getIndexLeaseToken, token)
                .set(KnowledgeDoc::getIndexLeaseUntil, now.plusMinutes(LEASE_MINUTES)));
        return new Task(doc.getId(), token, doc.getContent());
    }

    public boolean renew(Task task) {
        return docs.extendLease(task.docId(), task.token(), LocalDateTime.now(clock).plusMinutes(LEASE_MINUTES)) == 1;
    }

    @Transactional
    public boolean complete(Task task, List<Chunk> result) {
        KnowledgeDoc current = docs.selectOne(Wrappers.<KnowledgeDoc>lambdaQuery()
                .eq(KnowledgeDoc::getId, task.docId()).eq(KnowledgeDoc::getIndexLeaseToken, task.token())
                .eq(KnowledgeDoc::getIndexStatus, 1).last("FOR UPDATE"));
        if (current == null) {
            return false;
        }
        if (result.isEmpty()) {
            throw new IllegalStateException("正文没有可索引的文本");
        }

        var oldKeys = chunks.activeVectorKeys(task.docId());
        chunks.retire(task.docId());
        vectors.removeAfterCommit(oldKeys);
        for (int start = 0; start < result.size(); start += BATCH_SIZE) {
            chunks.insertBatch(result.subList(start, Math.min(start + BATCH_SIZE, result.size())));
        }
        vectors.confirmInTransaction(result.stream().map(Chunk::vectorKey).toList());

        boolean autoPublish = Boolean.TRUE.equals(current.getPublishAfterIndex()) && current.getPublishStatus() == 0;
        docs.update(null, Wrappers.<KnowledgeDoc>lambdaUpdate().eq(KnowledgeDoc::getId, task.docId())
                .set(KnowledgeDoc::getChunkCount, result.size()).set(KnowledgeDoc::getIndexStatus, 2)
                .set(KnowledgeDoc::getIndexFailReason, "").set(KnowledgeDoc::getIndexLeaseToken, null)
                .set(KnowledgeDoc::getIndexLeaseUntil, null).set(KnowledgeDoc::getPublishAfterIndex, false)
                .set(autoPublish, KnowledgeDoc::getPublishStatus, 1)
                .set(autoPublish, KnowledgeDoc::getPublishTime, LocalDateTime.now(clock)));
        return true;
    }

    public void fail(Task task, String reason) {
        docs.update(null, Wrappers.<KnowledgeDoc>lambdaUpdate().eq(KnowledgeDoc::getId, task.docId())
                .eq(KnowledgeDoc::getIndexLeaseToken, task.token()).eq(KnowledgeDoc::getIndexStatus, 1)
                .set(KnowledgeDoc::getIndexStatus, 3).set(KnowledgeDoc::getIndexFailReason, reason)
                .set(KnowledgeDoc::getIndexLeaseToken, null).set(KnowledgeDoc::getIndexLeaseUntil, null));
    }
}
