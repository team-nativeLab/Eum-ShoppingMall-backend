package com.example.shopping.global.mail;

/** 고객에게 메일을 보낸다. 메일 서버 설정(MAIL_HOST)이 없으면 보내지 않고 로그만 남긴다. */
public interface EmailSender {

	/** 메일 서버 설정이 있어 실제로 보낼 수 있는지. 보낸 사실을 기록하는 곳은 먼저 확인해야 한다. */
	default boolean isConfigured() {
		return true;
	}

	/** @throws EmailSendException 메일 서버가 받지 않았거나 받았는지 알 수 없는 경우 */
	void send(String to, String subject, String text);

	class EmailSendException extends RuntimeException {

		private final boolean rejected;

		public EmailSendException(String message, Throwable cause) {
			this(message, cause, false);
		}

		/** @param rejected 메일 서버가 받지 않은 것이 확실하면 true. 응답이 끊겨 받았는지 모르면 false */
		public EmailSendException(String message, Throwable cause, boolean rejected) {
			super(message, cause);
			this.rejected = rejected;
		}

		/** 가지 않은 것이 확실한지. false면 이미 갔을 수도 있어 다시 보내면 두 번 갈 수 있다. */
		public boolean isRejected() {
			return rejected;
		}
	}
}
