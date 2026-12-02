package com.wedding.guestbook.character;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.wedding.guestbook.storage.StorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 기본 캐릭터 그림을 서버가 켜질 때 저장소에 올린다.
 * 그림 파일은 코드와 함께 배포되고(resources/presets), 하객 화면은 다른 캐릭터와 똑같이 저장소 주소로 받는다.
 * 그래서 저장소를 로컬 폴더에서 R2 로 바꿔도 이 클래스와 하객 화면은 그대로다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresetAssets {

	private final StorageService storage;

	@EventListener(ApplicationReadyEvent.class)
	public void upload() {
		for (CharacterPreset preset : CharacterPreset.values()) {
			put(preset.imageKey());
			put(preset.spriteKey());
		}
		log.info("기본 캐릭터 그림 업로드 완료 ({}개)", CharacterPreset.values().length);
	}

	private void put(String key) {
		try (InputStream in = new ClassPathResource(key).getInputStream()) {
			storage.put(key, in.readAllBytes(), "image/png");
		}
		catch (IOException e) {
			throw new UncheckedIOException("기본 캐릭터 그림이 없습니다: " + key, e);
		}
	}
}
