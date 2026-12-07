package com.classfit.controller.admin;

import com.classfit.dto.AdminKnowledgeDTO;
import com.classfit.dto.AdminKnowledgeDTO.KnowledgeCreateRequest;
import com.classfit.dto.AdminKnowledgeDTO.KnowledgeEditRequest;
import com.classfit.dto.AdminKnowledgeDTO.Query;
import com.classfit.result.PageResult;
import com.classfit.result.Result;
import com.classfit.service.AdminKnowledgeService;
import com.classfit.service.KnowledgeImportService;
import com.classfit.vo.AdminKnowledgeVO.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/admin/knowledge")
@RequiredArgsConstructor
@Tag(name = "知识库")
public class AdminKnowledgeController {
    private final AdminKnowledgeService knowledge;
    private final KnowledgeImportService imports;

    @GetMapping("/page")
    @Operation(summary = "知识库分页",
            description = "支持标题或摘要搜索，按分类、发布状态和索引状态组合筛选。索引状态为 0 待索引、1 索引中、2 已索引、3 索引失败。")
    public Result<PageResult<KnowledgeRow>> page(@Valid @ParameterObject Query query) {
        return Result.success(knowledge.page(query));
    }

    @PostMapping
    @Operation(summary = "新增知识库文档", description = "正文支持纯文本和 Markdown。publishStatus=1 时索引成功后自动发布。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"title":"力量训练后的放松","category":"恢复","content":"训练后可逐步降低运动强度。",
                             "summary":"力量训练后的放松建议","source":"教研示例","tags":["力量","恢复"],"publishStatus":0}
                            """))))
    public Result<KnowledgeCreated> create(@Valid @RequestBody KnowledgeCreateRequest request) {
        return Result.success(knowledge.create(request, "/admin/knowledge"));
    }

    @PutMapping
    @Operation(summary = "编辑知识库文档", description = "正文实际变更后重新切片和索引。tags 传空数组可以清空标签。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"id":"9001","summary":"更新后的摘要","tags":["恢复"]}
                            """))))
    public Result<KnowledgeEdited> edit(@Valid @RequestBody KnowledgeEditRequest request) {
        return Result.success(knowledge.edit(request));
    }

    @PutMapping("/status")
    @Operation(summary = "知识库发布上下线", description = "完成索引后才能发布。下架后停止参与检索，已有切片和向量保留。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(examples = @ExampleObject(value = """
                            {"id":"9001","publishStatus":0,"reason":"复核文档内容"}
                            """))))
    public Result<KnowledgePublished> status(@Valid @RequestBody AdminKnowledgeDTO.KnowledgePublishRequest request) {
        return Result.success(knowledge.changeStatus(request));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "批量导入知识库",
            description = "单个 UTF-8 Markdown/TXT 文件（最多 10MB）和公开 HTTP(S) URL 列表二选一。URL 最多 20 条，逐篇排队索引。",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                            schema = @Schema(implementation = ImportForm.class))))
    public Result<KnowledgeImported> importDocs(
            @Parameter(hidden = true) @ModelAttribute ImportForm form) {
        return Result.success(imports.importDocs(form.getFile(), form.getUrls(), form.getDefaultPublishStatus(), form.getTag()));
    }

    @PostMapping("/{id}/retry-index")
    @Operation(summary = "失败索引重试", description = "待索引和索引失败时可重新投递。正在索引时返回 1208，已索引时返回 1203。")
    public Result<KnowledgeRetry> retry(
            @Parameter(description = "知识文档 ID", schema = @Schema(type = "string"), example = "9001")
            @PathVariable long id) {
        return Result.success(knowledge.retry(id));
    }

    @Data
    public static class ImportForm {
        @Schema(type = "string", format = "binary", description = "单个 Markdown/TXT 文件")
        private MultipartFile file;

        @Schema(description = "远程文本 URL，最多 20 条")
        private List<String> urls;

        @Schema(description = "0 未发布，1 索引成功后自动发布", defaultValue = "0")
        private int defaultPublishStatus = 0;

        @Schema(description = "统一标签，最多 20 字符")
        private String tag;
    }
}
