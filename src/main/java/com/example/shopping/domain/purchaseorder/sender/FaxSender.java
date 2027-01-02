package com.example.shopping.domain.purchaseorder.sender;

/**
 * 발주서를 팩스로 보낸다(#314). 팩스는 대행사(팝빌, 솔라피 등)를 거쳐 보낸다.
 * 대행사가 정해지면 이 인터페이스의 구현을 추가하고 @Primary를 붙여 NotConfiguredFaxSender 대신 쓰게 한다.
 * 구현은 외부 호출 상한 시간(연결 2초, 응답 10초)을 둬야 한다.
 */
public interface FaxSender {

	/** 대행사 설정이 있어 실제로 보낼 수 있는지. false면 보내지 않고 FAX_NOT_CONFIGURED로 남긴다. */
	boolean isConfigured();

	/**
	 * @param faxNumber 받는 팩스 번호
	 * @param title     발주서 제목
	 * @param text      발주서 본문
	 * @throws FaxSendException 대행사가 거절했거나 응답하지 않은 경우
	 */
	void send(String faxNumber, String title, String text);

	class FaxSendException extends RuntimeException {

		private final boolean rejected;

		/** @param rejected 대행사가 거절해 가지 않은 것이 확실하면 true. 응답이 끊겨 갔는지 모르면 false */
		public FaxSendException(String message, Throwable cause, boolean rejected) {
			super(message, cause);
			this.rejected = rejected;
		}

		public boolean isRejected() {
			return rejected;
		}
	}
}
