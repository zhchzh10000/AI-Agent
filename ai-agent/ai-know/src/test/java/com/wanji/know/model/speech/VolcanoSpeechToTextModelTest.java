package com.wanji.know.model.speech;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VolcanoSpeechToTextModelTest {

    @Test
    void extractText_fromResultObject() {
        String json = """
                {"result":{"text":"你好世界"}}
                """;
        assertEquals("你好世界", VolcanoSpeechToTextModel.extractText(json));
    }

    @Test
    void extractText_fromUtterancesArray() {
        String json = """
                {"result":{"utterances":[{"text":"你好"},{"text":"世界"}]}}
                """;
        assertEquals("你好世界", VolcanoSpeechToTextModel.extractText(json));
    }

    @Test
    void detectAudioFormat_wavMagic() {
        byte[] wav = "RIFFxxxxWAVEfmt ".getBytes();
        assertEquals("wav", VolcanoSpeechToTextModel.detectAudioFormat(wav, "voice.aac"));
    }

    @Test
    void detectAudioFormat_aacFilenameMapsToM4a() {
        byte[] unknown = {0x01, 0x02};
        assertEquals("m4a", VolcanoSpeechToTextModel.detectAudioFormat(unknown, "voice.aac"));
    }

    @Test
    void useFlashApi_onlyTurbo() {
        assertTrue(VolcanoSpeechToTextModel.useFlashApi("volc.bigasr.auc_turbo"));
        assertFalse(VolcanoSpeechToTextModel.useFlashApi("volc.seedasr.auc"));
    }
}
