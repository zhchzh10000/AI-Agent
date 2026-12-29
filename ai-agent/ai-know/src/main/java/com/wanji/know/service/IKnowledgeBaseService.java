package com.wanji.know.service;


import java.io.IOException;

public interface IKnowledgeBaseService {
    void createKnowledgeBase(Long kbId);

    void deleteKnowledgeBase(Long kbId);

    void rebuildIndex(String aliasName) throws IOException;
}
