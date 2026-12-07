package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.mapper.KnowledgeChunkMapper.Chunk;
import com.classfit.service.KnowledgeIndexTasks.Task;
import com.classfit.support.KnowledgeEmbeddingClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeIndexWorker {
    private static final int CHUNK_SIZE = 700;
    private static final int OVERLAP = 80;

    private final KnowledgeIndexTasks tasks;
    private final KnowledgeEmbeddingClient embedding;
    private final KnowledgeVectors vectors;

    @Scheduled(scheduler = "knowledgeIndexScheduler", fixedDelayString = "${classfit.knowledge.index-delay:2000}")
    public void run() {
        Task task = tasks.claim();
        if (task == null) {
            return;
        }
        List<Chunk> result = new ArrayList<>();
        try {
            if (!build(task, result)) {
                vectors.discard(result.stream().map(Chunk::vectorKey).toList());
                return;
            }
        } catch (RuntimeException e) {
            vectors.discard(result.stream().map(Chunk::vectorKey).toList());
            fail(task, e);
            return;
        }
        try {
            if (!tasks.complete(task, result)) {
                vectors.discard(result.stream().map(Chunk::vectorKey).toList());
            }
        } catch (RuntimeException e) {
            fail(task, e);
        }
    }

    private boolean build(Task task, List<Chunk> result) {
        List<String> texts = split(task.content());
        int dimension = 0;
        for (int start = 0; start < texts.size(); start += KnowledgeIndexTasks.BATCH_SIZE) {
            if (!tasks.renew(task)) {
                return false;
            }
            List<String> batch = texts.subList(start, Math.min(start + KnowledgeIndexTasks.BATCH_SIZE, texts.size()));
            var encoded = embedding.embed(batch);
            var entries = new LinkedHashMap<String, String>();
            for (int i = 0; i < batch.size(); i++) {
                String text = batch.get(i);
                String vector = encoded.get(i);
                int currentDimension = (int) vector.chars().filter(c -> c == ',').count() + 1;
                if (dimension != 0 && dimension != currentDimension) {
                    throw new IllegalStateException("Embedding 返回的向量维度不一致");
                }
                dimension = currentDimension;
                long id = IdWorker.getId();
                String key = "kb:vec:" + id;
                entries.put(key, vector);
                result.add(new Chunk(id, task.docId(), start + i, text, hash(text),
                        text.codePointCount(0, text.length()), key, embedding.model()));
            }
            vectors.stage(entries);
        }
        return true;
    }

    private void fail(Task task, RuntimeException ex) {
        String reason = ex instanceof IllegalStateException
                ? ex.getMessage() : "知识文档索引写入失败，请检查数据库、Redis 和服务日志";
        tasks.fail(task, reason);
        log.warn("知识文档 {} 索引失败：{}", task.docId(), reason);
    }

    private static List<String> split(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("正文没有可索引的文本");
        }
        String text = content.strip();
        List<String> result = new ArrayList<>();
        int cursor = 0;
        while (cursor < text.length()) {
            int end = text.offsetByCodePoints(cursor, Math.min(CHUNK_SIZE, text.codePointCount(cursor,
                    Math.min(text.length(), cursor + CHUNK_SIZE * 2))));
            if (end < text.length()) {
                int paragraphEnd = text.lastIndexOf('\n', end - 1) + 1;
                if (paragraphEnd > cursor + CHUNK_SIZE / 2) {
                    end = paragraphEnd;
                }
            }
            String chunk = text.substring(cursor, end).strip();
            if (!chunk.isEmpty()) {
                result.add(chunk);
            }
            if (end == text.length()) {
                break;
            }
            cursor = text.offsetByCodePoints(end, -OVERLAP);
        }
        return result;
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("无法生成切片摘要", e);
        }
    }
}
