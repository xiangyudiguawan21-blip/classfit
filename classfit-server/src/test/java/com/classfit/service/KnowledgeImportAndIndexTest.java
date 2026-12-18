package com.classfit.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.classfit.dto.AdminKnowledgeDTO.KnowledgePublishRequest;
import com.classfit.entity.KnowledgeDoc;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.support.KnowledgeEmbeddingClient;
import com.classfit.support.KnowledgeRemoteSource;
import com.classfit.vo.AdminKnowledgeVO.KnowledgeCreated;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockMultipartFile;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class KnowledgeImportAndIndexTest {
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"),ZoneOffset.UTC);
    private final AdminKnowledgeService knowledge=mock(AdminKnowledgeService.class);
    private final KnowledgeImportService imports=new KnowledgeImportService(knowledge,mock(KnowledgeRemoteSource.class));

    @Test void acceptsMdAndTxtAndRejectsPdfAndOverLimit(){
        when(knowledge.create(any(),eq("/admin/knowledge/import"))).thenReturn(new KnowledgeCreated("2133593655138955266",0,0,0,"fixture"));
        for(String name:List.of("guide.md","guide.txt")){
            var result=imports.importDocs(new MockMultipartFile("file",name,"text/plain","test".getBytes(java.nio.charset.StandardCharsets.UTF_8)),null,0,null);
            assertEquals(1,result.accepted()); assertEquals(0,result.rejected());
        }
        var pdf=new MockMultipartFile("file","guide.pdf","application/pdf",new byte[]{1});
        assertEquals(1502,assertThrows(BusinessException.class,()->imports.importDocs(pdf,null,0,null)).getCode());
        var huge=new MockMultipartFile("file","guide.txt","text/plain",new byte[10*1024*1024+1]);
        assertEquals(1502,assertThrows(BusinessException.class,()->imports.importDocs(huge,null,0,null)).getCode());
        verify(knowledge,times(2)).create(any(),anyString());
    }

    @Test void indexStateGuardsAndRetryFromPendingOrFailed(){
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),""),KnowledgeDoc.class);
        var mapper=mock(KnowledgeMapper.class);
        var service=new AdminKnowledgeService(mapper,mock(KnowledgeChunkMapper.class),mock(KnowledgeVectors.class),mock(OperationLogMapper.class),CLOCK);
        var doc=new KnowledgeDoc();doc.setId(1L);doc.setPublishStatus(0);
        when(mapper.selectOne(any())).thenReturn(doc);
        for(int state:List.of(0,1,3)){
            doc.setIndexStatus(state);
            assertEquals(1003,assertThrows(BusinessException.class,()->service.changeStatus(new KnowledgePublishRequest("1",1,""))).getCode());
        }
        doc.setIndexStatus(1);
        assertEquals(1208,assertThrows(BusinessException.class,()->service.retry(1)).getCode());
        doc.setIndexStatus(2);
        assertEquals(1203,assertThrows(BusinessException.class,()->service.retry(1)).getCode());
        assertEquals(1,service.changeStatus(new KnowledgePublishRequest("1",1,"")).publishStatus());
        for(int state:List.of(0,3)){doc.setIndexStatus(state);assertEquals(1,service.retry(1).indexStatus());}
    }

    @Test void indexWorkerCompletesOrMarksFailureWithoutPublishingInvalidVectors(){
        var tasks=mock(KnowledgeIndexTasks.class);
        var embedding=mock(KnowledgeEmbeddingClient.class);
        var vectors=mock(KnowledgeVectors.class);
        var task=new KnowledgeIndexTasks.Task(1L,"lease","A fixture paragraph");
        when(tasks.claim()).thenReturn(task);when(tasks.renew(task)).thenReturn(true);
        when(embedding.embed(anyList())).thenReturn(List.of("0.1,0.2"));
        when(tasks.complete(eq(task),anyList())).thenReturn(true);
        var worker=new KnowledgeIndexWorker(tasks,embedding,vectors);
        worker.run();
        verify(tasks).complete(eq(task),argThat(chunks->chunks.size()==1));
        verify(tasks,never()).fail(any(),anyString());
        when(embedding.embed(anyList())).thenThrow(new IllegalStateException("fixture embedding failure"));
        worker.run();
        verify(tasks).fail(task,"fixture embedding failure");
    }
}
