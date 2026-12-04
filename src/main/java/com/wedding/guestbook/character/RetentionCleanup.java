package com.wedding.guestbook.character;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.wedding.guestbook.config.AppProperties;
import com.wedding.guestbook.storage.StorageService;

import lombok.extern.slf4j.Slf4j;

/**
 * 보관 기간이 끝나면 포트폴리오 활용에 동의하지 않은 하객 캐릭터와 관리자가 삭제한 캐릭터를 지운다 (app.retention.delete-at, 2027-05-01 — 예식 4월 10일 뒤).
 * 동의 문구에 "포트폴리오 활용에 동의하지 않으면 캐릭터와 메시지는 2027년 5월 1일에 삭제돼요" 라고 약속해서, 사람이 잊어도 서버가 날짜를 보고 스스로 지운다.
 * 포트폴리오에 동의했고 삭제되지 않은 캐릭터만 남긴다. 매시간 확인하고, 날짜가 지났으면 대상 캐릭터를 지운다 (이미 지운 뒤에는 지울 파일이 없다).
 * 웨딩 갤러리 사진은 하객 정보가 아니라 지우지 않는다.
 */
@Slf4j
@Component
public class RetentionCleanup {

	private final CharacterService service;
	private final StorageService storage;
	private final OffsetDateTime deleteAt;

	@Autowired
	public RetentionCleanup(CharacterService service, StorageService storage, AppProperties props) {
		this(service, storage, props.retention().deleteAt());
	}

	RetentionCleanup(CharacterService service, StorageService storage, OffsetDateTime deleteAt) {
		this.service = service;
		this.storage = storage;
		this.deleteAt = deleteAt;
	}

	@Scheduled(cron = "0 0 * * * *", zone = "Asia/Seoul")
	public void run() {
		run(OffsetDateTime.now());
	}

	void run(OffsetDateTime now) {
		if (now.isBefore(deleteAt)) {
			return;
		}
		List<String> files = service.purgeExpired();
		// 파일은 DB 트랜잭션(purgeExpired)이 끝난 뒤에 지운다
		for (String key : files) {
			storage.delete(key);
		}
		if (!files.isEmpty()) {
			log.info("보관 기간({}) 종료: 포트폴리오 비동의·관리자 삭제 캐릭터 파일 {}개 삭제", deleteAt, files.size());
		}
	}
}
