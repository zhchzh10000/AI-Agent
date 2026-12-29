package com.wanji.know.model.speech;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 火山豆包流式 ASR WebSocket 二进制协议（v3 sauc）。
 */
final class VolcanoSaucProtocol {

    private static final int PROTOCOL_VERSION = 1;
    private static final int HEADER_SIZE_UNITS = 1;

    static final int MSG_FULL_CLIENT = 0x1;
    static final int MSG_AUDIO_ONLY = 0x2;
    static final int MSG_SERVER_FULL = 0x9;
    static final int MSG_SERVER_ERROR = 0xF;

    static final int FLAG_POS_SEQ = 0x1;
    static final int FLAG_LAST_AUDIO = 0x2;

    static final int SERIAL_JSON = 0x1;
    static final int SERIAL_NONE = 0x0;
    static final int COMPRESS_NONE = 0x0;
    static final int COMPRESS_GZIP = 0x1;

    private VolcanoSaucProtocol() {
    }

    static byte[] buildFullClientRequest(int seq, JSONObject payload) {
        byte[] json = JSONUtil.toJsonStr(payload).getBytes(StandardCharsets.UTF_8);
        byte[] compressed = gzip(json);
        return buildFrame(MSG_FULL_CLIENT, FLAG_POS_SEQ, SERIAL_JSON, COMPRESS_GZIP, seq, true, compressed);
    }

    static byte[] buildAudioRequest(int seq, byte[] audio, boolean isLast) {
        int flags = isLast ? FLAG_LAST_AUDIO : FLAG_POS_SEQ;
        byte[] compressed = gzip(audio);
        return buildFrame(MSG_AUDIO_ONLY, flags, SERIAL_NONE, COMPRESS_GZIP, seq, !isLast, compressed);
    }

    static ParsedResponse parseResponse(byte[] msg) {
        ParsedResponse out = new ParsedResponse();
        if (msg == null || msg.length < 4) {
            return out;
        }
        int headerUnits = msg[0] & 0x0F;
        int messageType = (msg[1] >> 4) & 0x0F;
        int flags = msg[1] & 0x0F;
        int serialization = (msg[2] >> 4) & 0x0F;
        int compression = msg[2] & 0x0F;

        byte[] payload = new byte[msg.length - headerUnits * 4];
        System.arraycopy(msg, headerUnits * 4, payload, 0, payload.length);

        if ((flags & FLAG_POS_SEQ) != 0 && payload.length >= 4) {
            out.sequence = ByteBuffer.wrap(payload, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt();
            payload = slice(payload, 4);
        }
        out.lastPackage = (flags & FLAG_LAST_AUDIO) != 0;
        if ((flags & 0x04) != 0 && payload.length >= 4) {
            out.event = ByteBuffer.wrap(payload, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt();
            payload = slice(payload, 4);
        }

        if (messageType == MSG_SERVER_FULL && payload.length >= 4) {
            int size = ByteBuffer.wrap(payload, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt();
            payload = slice(payload, 4);
            if (size > 0 && payload.length >= size) {
                payload = slice(payload, 0, size);
            }
        } else if (messageType == MSG_SERVER_ERROR && payload.length >= 8) {
            out.errorCode = ByteBuffer.wrap(payload, 0, 4).order(ByteOrder.BIG_ENDIAN).getInt();
            int errSize = ByteBuffer.wrap(payload, 4, 4).order(ByteOrder.BIG_ENDIAN).getInt();
            payload = slice(payload, 8);
            if (errSize > 0 && payload.length >= errSize) {
                out.errorMessage = new String(slice(payload, 0, errSize), StandardCharsets.UTF_8);
            }
            out.error = true;
            return out;
        }

        if (payload.length == 0) {
            return out;
        }
        if (compression == COMPRESS_GZIP) {
            payload = gunzip(payload);
        }
        if (serialization == SERIAL_JSON && payload.length > 0) {
            JSONObject json = JSONUtil.parseObj(new String(payload, StandardCharsets.UTF_8));
            out.payload = json;
            out.text = json.getByPath("result.text", String.class);
            if (out.text == null) {
                out.text = json.getStr("text");
            }
        }
        return out;
    }

    private static byte[] buildFrame(int messageType, int flags, int serialization, int compression,
                                     int seq, boolean includeSeq, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write((PROTOCOL_VERSION << 4) | HEADER_SIZE_UNITS);
        out.write((messageType << 4) | flags);
        out.write((serialization << 4) | compression);
        out.write(0);
        if (includeSeq) {
            out.write(intToBytes(seq), 0, 4);
        }
        out.write(intToBytes(payload.length), 0, 4);
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    private static byte[] intToBytes(int value) {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array();
    }

    private static byte[] gzip(byte[] data) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bos)) {
                gzip.write(data);
            }
            return bos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("gzip compress failed", e);
        }
    }

    private static byte[] gunzip(byte[] data) {
        try {
            ByteArrayInputStream bis = new ByteArrayInputStream(data);
            try (GZIPInputStream gzip = new GZIPInputStream(bis);
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                gzip.transferTo(bos);
                return bos.toByteArray();
            }
        } catch (Exception e) {
            throw new IllegalStateException("gzip decompress failed", e);
        }
    }

    private static byte[] slice(byte[] src, int offset) {
        byte[] out = new byte[src.length - offset];
        System.arraycopy(src, offset, out, 0, out.length);
        return out;
    }

    private static byte[] slice(byte[] src, int offset, int len) {
        byte[] out = new byte[len];
        System.arraycopy(src, offset, out, 0, len);
        return out;
    }

    static final class ParsedResponse {
        int sequence;
        int event;
        boolean lastPackage;
        boolean error;
        int errorCode;
        String errorMessage;
        JSONObject payload;
        String text;
    }
}
