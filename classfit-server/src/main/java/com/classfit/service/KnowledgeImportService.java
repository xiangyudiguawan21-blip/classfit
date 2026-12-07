package com.classfit.service;

import com.classfit.dto.AdminKnowledgeDTO.KnowledgeCreateRequest;
import com.classfit.exception.BusinessException;
import com.classfit.support.KnowledgeRemoteSource;
import com.classfit.vo.AdminKnowledgeVO.KnowledgeImportFailure;
import com.classfit.vo.AdminKnowledgeVO.KnowledgeImported;
import com.classfit.vo.AdminKnowledgeVO.KnowledgeImportTask;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KnowledgeImportService {
    private final AdminKnowledgeService knowledge;
    private final KnowledgeRemoteSource remote;

    public KnowledgeImported importDocs(MultipartFile file, List<String> urls, int defaultPublishStatus, String tag) {
        boolean hasUrls = urls != null && !urls.isEmpty();
        if ((file != null) == hasUrls || (hasUrls && (urls.size() > 20
                || urls.stream().anyMatch(url -> url == null || url.isBlank() || url.length() > 2048)))
                || defaultPublishStatus < 0 || defaultPublishStatus > 1 || (tag != null && tag.length() > 20)) {
            throw new BusinessException(1003, "请提供一个文件或 1～20 个 URL，发布状态须为 0 或 1，标签不得超过 20 字符");
        }
        List<String> tags = tag == null || tag.isBlank() ? List.of() : List.of(tag);
        String batchId = UUID.randomUUID().toString();
        if (file != null) {
            String filename = filename(file.getOriginalFilename());
            if (!KnowledgeRemoteSource.isSupportedFilename(filename) || file.getSize() > KnowledgeRemoteSource.MAX_BYTES) {
                throw new BusinessException(1502, "仅支持不超过 10MB 的 Markdown/TXT 文本");
            }
            try {
                var task = accept(filename, filename, file.getBytes(), defaultPublishStatus, tags);
                return new KnowledgeImported(batchId, 1, 1, 0, List.of(task), List.of());
            } catch (IOException e) {
                throw new BusinessException(1502, "无法读取上传的知识文档");
            }
        }

        List<KnowledgeImportTask> tasks = new ArrayList<>();
        List<KnowledgeImportFailure> failures = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) {
            try {
                var input = remote.fetch(urls.get(i).strip());
                tasks.add(accept(input.filename(), truncate(input.source(), 255), input.body(), defaultPublishStatus, tags));
            } catch (BusinessException e) {
                failures.add(new KnowledgeImportFailure("URL " + (i + 1), e.getCode(), e.getMessage()));
            }
        }
        if (tasks.isEmpty()) {
            var failure = failures.get(0);
            throw new BusinessException(failure.code(), failure.source() + " " + failure.message());
        }
        return new KnowledgeImported(batchId, urls.size(), tasks.size(), failures.size(), tasks, failures);
    }

    private KnowledgeImportTask accept(String filename, String source, byte[] bytes, int publishStatus, List<String> tags) {
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (IOException e) {
            throw new BusinessException(1502, "导入文档须使用 UTF-8 编码");
        }
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }
        if (content.isBlank() || content.indexOf(0) >= 0) {
            throw new BusinessException(1502, "导入文档须为非空文本");
        }
        String title = KnowledgeRemoteSource.isSupportedFilename(filename)
                ? filename.substring(0, filename.lastIndexOf('.')) : filename;
        if (title.isBlank()) {
            throw new BusinessException(1003, "导入文档缺少标题");
        }
        var created = knowledge.create(new KnowledgeCreateRequest(truncate(title, 200), "", content, "",
                truncate(source, 255), tags, publishStatus), "/admin/knowledge/import");
        return new KnowledgeImportTask(created.id(), created.indexStatus());
    }

    private static String filename(String name) {
        if (name == null) {
            return "";
        }
        String path = name.replace('\\', '/');
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String truncate(String value, int max) {
        return value.substring(0, value.offsetByCodePoints(0, Math.min(max, value.codePointCount(0, value.length()))));
    }
}
