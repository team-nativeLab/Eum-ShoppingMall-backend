package com.example.shopping.global.mail;

import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import jakarta.mail.MessagingException;

/** SMTP로 보낸다. AWS SES SMTP, 사내 메일 서버 등 SMTP를 지원하는 어느 곳이든 쓸 수 있다. */
class SmtpEmailSender implements EmailSender {

	private final JavaMailSender mailSender;
	private final String from;

	SmtpEmailSender(JavaMailSender mailSender, String from) {
		this.mailSender = mailSender;
		this.from = from;
	}

	@Override
	public void send(String to, String subject, String text) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(to);
		message.setSubject(subject);
		message.setText(text);
		try {
			mailSender.send(message);
		} catch (MailException e) {
			throw new EmailSendException("Could not send mail", e, rejected(e));
		}
	}

	/**
	 * 메일 서버가 받지 않은 것이 확실한지. 로그인·접속에 실패했거나 서버가 거절 코드(4xx·5xx)로 답한 때만 그렇다.
	 * 본문을 보낸 뒤 응답을 받지 못했거나 연결을 닫다가 실패했으면 이미 받았을 수 있다.
	 */
	private static boolean rejected(MailException e) {
		if (e instanceof MailAuthenticationException || e instanceof MailParseException
				|| e instanceof MailPreparationException) {
			return true;
		}
		if (!(e instanceof MailSendException sendException)) {
			return false;
		}
		Exception[] failures = sendException.getMessageExceptions();
		if (failures.length == 0) {
			return false;
		}
		// 접속에 실패하면 스프링은 그 예외를 원인이자 각 메일의 실패 이유로 함께 담는다.
		if (sendException.getCause() == failures[0]) {
			return true;
		}
		return refusedByServer(failures[0]);
	}

	private static boolean refusedByServer(Exception failure) {
		for (Exception e = failure; e != null; e = e instanceof MessagingException next ? next.getNextException() : null) {
			int code = switch (e) {
				case SMTPSendFailedException sendFailed -> sendFailed.getReturnCode();
				case SMTPSenderFailedException senderFailed -> senderFailed.getReturnCode();
				case SMTPAddressFailedException addressFailed -> addressFailed.getReturnCode();
				default -> 0;
			};
			if (code >= 400 && code < 600) {
				return true;
			}
		}
		return false;
	}
}
