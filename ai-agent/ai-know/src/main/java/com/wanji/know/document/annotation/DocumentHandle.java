package com.wanji.know.document.annotation;


import com.wanji.know.constant.DocumentType;

import java.lang.annotation.*;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Documented
public @interface DocumentHandle {

    DocumentType value();
}
