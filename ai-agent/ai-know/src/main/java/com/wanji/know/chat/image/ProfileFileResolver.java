package com.wanji.know.chat.image;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.config.WanjiConfig;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.file.FileUploadUtils;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 上传目录文件安全解析：只允许 {@code /profile/...} 等上传路径，真实路径必须位于 profile 根目录内。
 *
 * <p>路径安全不等于调用者授权；调用方仍需校验会话、附件与上传人归属。</p>
 */
@Component
public class ProfileFileResolver {

    public Path resolve(String filePath) {
        if (StrUtil.isBlank(filePath)) {
            throw new ServiceException("文件路径不能为空");
        }
        try {
            Path profileRoot = Path.of(WanjiConfig.getProfile()).toRealPath();
            Path source = FileUploadUtils.getRealPath(filePath.trim()).toRealPath();
            if (!source.startsWith(profileRoot) || !Files.isRegularFile(source)) {
                throw new ServiceException("文件不存在或路径无效");
            }
            return source;
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("文件不存在或路径无效");
        }
    }
}
