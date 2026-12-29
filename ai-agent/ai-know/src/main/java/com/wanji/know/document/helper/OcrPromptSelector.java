package com.wanji.know.document.helper;

import lombok.extern.slf4j.Slf4j;

import java.awt.image.BufferedImage;

/**
 * 根据图片像素特征在文档 prompt 与场景 prompt 之间选择（毫秒级，无额外模型调用）。
 */
@Slf4j
final class OcrPromptSelector {

    static final String DEFAULT_DOCUMENT_PROMPT = "<image>\n<|grounding|>Convert the document to markdown.";
    static final String DEFAULT_SCENE_PROMPT = "<image>\nFree OCR.";

    private OcrPromptSelector() {
    }

    static OcrPromptProfile detectProfile(BufferedImage image) {
        if (image == null) {
            return OcrPromptProfile.DOCUMENT;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        if (w < 1 || h < 1) {
            return OcrPromptProfile.DOCUMENT;
        }

        double aspect = (double) Math.max(w, h) / Math.min(w, h);
        int step = Math.max(1, Math.min(w, h) / 64);

        int lightPixels = 0;
        int colorfulPixels = 0;
        int total = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int rgb = image.getRGB(x, y);
                int r = (rgb >> 16) & 0xff;
                int g = (rgb >> 8) & 0xff;
                int b = rgb & 0xff;
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                if (r > 210 && g > 210 && b > 210) {
                    lightPixels++;
                }
                if (max - min > 40) {
                    colorfulPixels++;
                }
                total++;
            }
        }
        if (total == 0) {
            return OcrPromptProfile.DOCUMENT;
        }

        double lightRatio = (double) lightPixels / total;
        double colorfulRatio = (double) colorfulPixels / total;

        OcrPromptProfile profile;
        if (aspect >= 2.2 && lightRatio < 0.55) {
            profile = OcrPromptProfile.SCENE;
        } else if (colorfulRatio > 0.25 && lightRatio < 0.45) {
            profile = OcrPromptProfile.SCENE;
        } else if (lightRatio >= 0.38 && aspect <= 2.0) {
            profile = OcrPromptProfile.DOCUMENT;
        } else if (lightRatio < 0.35 || aspect > 1.8) {
            profile = OcrPromptProfile.SCENE;
        } else {
            profile = OcrPromptProfile.DOCUMENT;
        }

        log.debug("OCR prompt 自动判定: profile={} aspect={} lightRatio={} colorfulRatio={} size={}x{}",
                profile, String.format("%.2f", aspect), String.format("%.2f", lightRatio),
                String.format("%.2f", colorfulRatio), w, h);
        return profile;
    }

    static String promptFor(OcrPromptProfile profile, String documentPrompt, String scenePrompt) {
        if (profile == OcrPromptProfile.SCENE) {
            return scenePrompt;
        }
        return documentPrompt;
    }
}
