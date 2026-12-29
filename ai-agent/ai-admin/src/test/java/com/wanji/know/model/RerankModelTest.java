package com.wanji.know.model;


import cn.hutool.json.JSONUtil;
import com.wanji.WanjiApplication;
import com.wanji.know.model.rerank.Rerank;
import com.wanji.know.model.rerank.RerankModel;
import com.wanji.know.model.rerank.RerankRequest;
import com.wanji.know.model.rerank.RerankResponse;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

@SpringBootTest(classes = WanjiApplication.class)
@DisplayName("重排序模型测试")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Slf4j
public class RerankModelTest {

    @Autowired
    private ModelManager modelManager;

    @Test
    @DisplayName("测试重排序模型")
    void testRerankModel() {
        // 创建一个RerankModel对象
        RerankModel rerankModel = modelManager.getRerankModel();

        RerankRequest request = RerankRequest.builder()
                .rerank(Rerank.builder()
                        .query("Apple")
                        .documents(
                                List.of(
                                        "apple",
                                        "banana",
                                        "fruit",
                                        "vegetable"
                                )
                        )
                        .build()
                ).build();
        RerankResponse response = rerankModel.call(request);
        log.info("重排序结果：{}", JSONUtil.toJsonStr(response.getResults()));
        log.info("重排序元数据：{}", JSONUtil.toJsonStr(response.getMetadata()));

    }
}
