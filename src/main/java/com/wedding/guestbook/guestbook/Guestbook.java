package com.wedding.guestbook.guestbook;

import java.time.OffsetDateTime;

import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Guestbook {

	public enum Status {
		OPEN, READ_ONLY
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String groomName;

	private String brideName;

	private OffsetDateTime weddingAt;

	@Enumerated(EnumType.STRING)
	private Status status;

	private int maxCharacters;

	private String venueName;

	private String venueAddress;

	private String transitSubway;

	private String transitBus;

	private String transitParking;

	@JdbcTypeCode(SqlTypes.JSON)
	private List<Account> groomAccounts = new ArrayList<>();

	@JdbcTypeCode(SqlTypes.JSON)
	private List<Account> brideAccounts = new ArrayList<>();

	/** 신랑·신부 말풍선 멘트 (관리자 입력, 각 1개) */
	private String groomMessage;

	private String brideMessage;

	@Column(insertable = false, updatable = false)
	private OffsetDateTime createdAt;

	/** 계좌 하나. 하객 화면 "마음 전하실 곳" 에 보인다 */
	public record Account(String holder, String bank, String number) {
	}

	/** 관리자 화면에서 예식 정보를 저장한다 (트랜잭션이 끝나면 변경 감지로 저장) */
	void updateInfo(GuestbookInfo info) {
		groomName = info.groomName();
		brideName = info.brideName();
		weddingAt = info.weddingAt();
		venueName = info.venueName();
		venueAddress = info.venueAddress();
		transitSubway = info.transitSubway();
		transitBus = info.transitBus();
		transitParking = info.transitParking();
		groomAccounts = new ArrayList<>(info.groomAccounts());
		brideAccounts = new ArrayList<>(info.brideAccounts());
		groomMessage = info.groomMessage();
		brideMessage = info.brideMessage();
	}
}
