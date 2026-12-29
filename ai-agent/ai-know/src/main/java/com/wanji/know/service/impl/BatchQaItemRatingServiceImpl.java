package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.BatchQaItem;
import com.wanji.know.domain.dto.BatchQaItemRatingRequest;
import com.wanji.common.utils.DateUtils;
import com.wanji.know.mapper.BatchQaItemMapper;
import com.wanji.know.service.IBatchQaItemRatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Date;

@Service
@RequiredArgsConstructor
public class BatchQaItemRatingServiceImpl implements IBatchQaItemRatingService {

    private final BatchQaItemMapper batchQaItemMapper;

    @Override
    public void saveRating(Long itemId, BatchQaItemRatingRequest body, String username) {
        BatchQaItem existing = batchQaItemMapper.selectById(itemId);
        if (existing == null) {
            throw new ServiceException("评测明细不存在或已删除");
        }
        Date now = DateUtils.getNowDate();
        String comment = StrUtil.blankToDefault(body.getRatingComment(), null);
        batchQaItemMapper.update(null, new LambdaUpdateWrapper<BatchQaItem>()
                .eq(BatchQaItem::getId, itemId)
                .set(BatchQaItem::getRatingScore, body.getRatingScore())
                .set(BatchQaItem::getRatingComment, comment)
                .set(BatchQaItem::getRatedAt, now)
                .set(BatchQaItem::getRatedBy, username)
                .set(BatchQaItem::getUpdateTime, now));
    }
}
