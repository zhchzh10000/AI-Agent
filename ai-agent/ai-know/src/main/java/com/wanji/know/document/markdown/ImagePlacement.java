package com.wanji.know.document.markdown;

/**
 * PDF 图片在页面上的位置信息（Y 坐标）。
 *
 * <p>从 knowledge-base-backend 移植。本场景附件解析不上传图片到对象存储
 * （图片走现有 Vision OCR），故 {@link CollectingPdfStripper} 的图片合并逻辑保持为空实现，
 * 仅保留该数据结构与方法签名，为后续统一解析接入对象存储预留。</p>
 *
 * @author wanji
 * @date 2026-07-30
 */
public class ImagePlacement {

    /** Y 坐标（页面顶部向下，与 getYDirAdj 一致） */
    public final float y;
    /** 图片 URL（本场景未使用） */
    public final String url;

    public ImagePlacement(float y, String url) {
        this.y = y;
        this.url = url;
    }
}
