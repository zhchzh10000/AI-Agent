package com.wanji.know.exception;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;


@EqualsAndHashCode(callSuper = true)
@Data
public class NullDocumentException extends RuntimeException {


    @Serial
    private static final long serialVersionUID = 1L;

    public NullDocumentException(String message) {
        super(message);
    }


}
