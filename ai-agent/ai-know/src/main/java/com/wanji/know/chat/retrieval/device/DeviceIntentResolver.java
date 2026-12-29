package com.wanji.know.chat.retrieval.device;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 从用户问题中识别设备意图，并与知识库里的设备标签做匹配。
 *
 * <p>匹配规则（宁缺毋滥）：
 * <ol>
 *   <li>问题包含设备全称，如「西门子TX及SX贴片机」；</li>
 *   <li>问题包含设备后缀，如「贴片机」「印刷机」「回流炉」「AOI」；</li>
 *   <li>问题包含品牌词，如「西门子」「GKG」「DEK」「JT」「德律」。</li>
 * </ol>
 * 「SMT设备」「设备」等泛化词不参与匹配，识别不到就返回 {@link DeviceIntent#none()}，
 * 后续查询扩展、过滤、提示词规则全部跳过。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeviceIntentResolver {

    private static final List<String> DEVICE_SUFFIXES = List.of("贴片机", "印刷机", "回流炉", "aoi");
    private static final List<String> DEVICE_BRANDS = List.of("西门子", "gkg", "dek", "jt", "德律");
    private static final List<String> COMPARISON_WORDS = List.of("对比", "区别", "差异", "分别", "相比", "比较");

    private final DeviceVocabularyService vocabularyService;

    public DeviceIntent resolve(String question, Collection<Long> knowledgeIds) {
        if (StrUtil.isBlank(question)) {
            return DeviceIntent.none();
        }
        List<String> vocabulary = vocabularyService.devicesForKnowledgeIds(knowledgeIds);
        if (CollUtil.isEmpty(vocabulary)) {
            return DeviceIntent.none();
        }
        String q = question.toLowerCase(Locale.ROOT);
        Set<String> matched = new LinkedHashSet<>();
        for (String device : vocabulary) {
            if (StrUtil.isBlank(device)) {
                continue;
            }
            String d = device.toLowerCase(Locale.ROOT);
            if (q.contains(d) || matchesSuffix(q, d) || matchesBrand(q, d)) {
                matched.add(device);
            }
        }
        if (matched.isEmpty()) {
            return DeviceIntent.none();
        }
        boolean comparison = matched.size() > 1 && containsAny(q, COMPARISON_WORDS);
        log.debug("[DeviceAware] intent question=\"{}\" matched={} comparison={}",
                StrUtil.maxLength(question, 60), matched, comparison);
        return new DeviceIntent(true, Collections.unmodifiableSet(matched), comparison);
    }

    private static boolean matchesSuffix(String question, String device) {
        for (String suffix : DEVICE_SUFFIXES) {
            if (device.endsWith(suffix) && question.contains(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesBrand(String question, String device) {
        for (String brand : DEVICE_BRANDS) {
            if (device.contains(brand) && question.contains(brand)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String question, List<String> words) {
        for (String word : words) {
            if (question.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
