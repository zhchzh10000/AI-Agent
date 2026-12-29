package com.wanji.know.service;

import java.io.IOException;

public interface IExternalLinkConverterService {


    String saveImage(String url) throws IOException;

    String htmlImageToInternalLinks(String html);
}
