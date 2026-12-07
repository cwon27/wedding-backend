package com.wedding.guestbook.storage;

/**
 * 하객 사진, 생성된 캐릭터 이미지 저장소.
 * 로컬 폴더(LocalStorageService) 또는 Cloudflare R2(R2StorageService). .env 의 STORAGE 로 고른다 (StorageConfig).
 *
 * <p>"private/" 로 시작하는 키(원본 사진, AI 원본)는 비공개다. 공개 주소를 만들지 않고, R2 에서는 공개 주소가 없는 버킷에 둔다.
 * 캐릭터 id 는 정원 목록에 그대로 나가서, 공개 경로에 두면 남의 원본 사진 주소를 만들 수 있다.
 */
public interface StorageService {

	String PRIVATE_PREFIX = "private/";

	static boolean isPrivate(String key) {
		return key.startsWith(PRIVATE_PREFIX);
	}

	/** key 경로에 저장한다. 예: characters/{id}/sprite-{무작위}.webp, private/characters/{id}/photo.jpg */
	void put(String key, byte[] content, String contentType);

	/** 없으면 예외 */
	byte[] get(String key);

	/** 없으면 아무것도 하지 않는다. 예: 후보를 다 만든 뒤 원본 사진 삭제 */
	void delete(String key);

	/** 브라우저가 이미지를 받아갈 수 있는 주소. 비공개 키면 IllegalArgumentException */
	String publicUrl(String key);
}
