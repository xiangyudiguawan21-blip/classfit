package com.classfit.service.impl;

import com.aliyun.oss.OSS;
import com.aliyun.oss.model.ObjectMetadata;
import com.classfit.config.OssProperties;
import com.classfit.exception.BusinessException;
import com.classfit.service.FileStorageService;
import com.classfit.vo.UploadVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageServiceImpl implements FileStorageService {

    private static final long MAX_SIZE = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");

    private final Clock clock;
    private final OSS ossClient;
    private final OssProperties ossProperties;

    @Override
    public UploadVO upload(MultipartFile file, String bizType) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(1502, "文件不能为空");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException(1502, "文件大小不能超过10MB");
        }
        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = originalName.lastIndexOf('.');
        String ext = dot < 0 ? "" : originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BusinessException(1502, "仅支持 jpg/png/webp 格式");
        }

        String type = bizType == null || bizType.isBlank() ? "avatar" : bizType;
        if (!Set.of("avatar", "review", "knowledge").contains(type)) {
            type = "avatar";
        }

        LocalDate today = LocalDate.now(clock);
        String year = String.valueOf(today.getYear());
        String month = String.format("%02d", today.getMonthValue());
        String day = String.format("%02d", today.getDayOfMonth());
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        String objectKey = type + "/" + year + "/" + month + "/" + day + "/" + fileName;
        try (InputStream in = file.getInputStream()) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(file.getSize());
            if (file.getContentType() != null) {
                metadata.setContentType(file.getContentType());
            }
            ossClient.putObject(ossProperties.getBucket(), objectKey, in, metadata);
        } catch (Exception e) {
            log.error("文件上传OSS失败, objectKey={}", objectKey, e);
            throw new BusinessException(1502, "文件上传失败，请稍后重试");
        }

        String url = buildUrl(objectKey);

        UploadVO vo = new UploadVO();
        vo.setUrl(url);
        vo.setFileName(fileName);
        vo.setSize((int) file.getSize());
        vo.setMimeType(file.getContentType());
        return vo;
    }

    private String buildUrl(String objectKey) {
        String host;
        if (ossProperties.getCustomDomain() == null || ossProperties.getCustomDomain().isBlank()) {
            String endpoint = ossProperties.getEndpoint().replaceFirst("^https?://", "");
            host = "https://" + ossProperties.getBucket() + "." + endpoint;
        } else {
            host = "https://" + ossProperties.getCustomDomain().replaceFirst("^https?://", "");
        }
        return host + "/" + objectKey;
    }
}
