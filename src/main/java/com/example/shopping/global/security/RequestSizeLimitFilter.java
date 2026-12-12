package com.example.shopping.global.security;

import java.io.IOException;
import java.util.regex.Pattern;

import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 요청 본문 크기를 제한한다. 제한이 없으면 로그인 같은 공개 API에 아주 큰 본문을 보내 서버 메모리를 고갈시킬 수 있다.
 * 파일 업로드(multipart)는 본문을 읽지 않고 크기만 본다. 이미지 여러 장을 한 번에 받는 상품 등록·수정(#285)만
 * spring.servlet.multipart.max-request-size까지 받고, 나머지 multipart는 한 장 업로드에 맞춘 상한(6MB)을 넘으면 413이다.
 * 크기를 밝히지 않은 multipart는 spring.servlet.multipart 설정이 제한한다.
 */
public class RequestSizeLimitFilter extends OncePerRequestFilter {

	/** 이미지 한 장(5MB)을 올리는 multipart 요청의 상한. 파일 외 파트와 경계 문자열 몫으로 1MB를 더 둔다. */
	public static final long SINGLE_FILE_MULTIPART_BYTES = 6L * 1024 * 1024;

	// 상품 등록(POST /api/v1/admin/products)과 수정(PATCH /api/v1/admin/products/{productId})
	private static final Pattern BULK_IMAGE_PATH = Pattern.compile("^/api/v1/admin/products(/[0-9]+)?$");

	private final long maxBytes;
	private final HandlerExceptionResolver resolver;

	public RequestSizeLimitFilter(long maxBytes, HandlerExceptionResolver resolver) {
		this.maxBytes = maxBytes;
		this.resolver = resolver;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String contentType = request.getContentType();
		if (contentType != null && contentType.toLowerCase().startsWith("multipart/")) {
			if (!isBulkImageRequest(request) && request.getContentLengthLong() > SINGLE_FILE_MULTIPART_BYTES) {
				resolver.resolveException(request, response, null, new BusinessException(ErrorCode.FILE_TOO_LARGE));
				return;
			}
			chain.doFilter(request, response);
			return;
		}
		// 크기를 미리 알려준 요청은 읽기 전에 거절한다.
		if (request.getContentLengthLong() > maxBytes) {
			resolver.resolveException(request, response, null, new BusinessException(ErrorCode.REQUEST_TOO_LARGE));
			return;
		}
		// 크기를 알려주지 않는 전송 방식(chunked)은 읽다가 한도를 넘는 순간 중단시킨다.
		chain.doFilter(new SizeLimitedRequest(request, maxBytes), response);
	}

	private static boolean isBulkImageRequest(HttpServletRequest request) {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		return BULK_IMAGE_PATH.matcher(path).matches();
	}

	private static class SizeLimitedRequest extends HttpServletRequestWrapper {

		private final long maxBytes;

		SizeLimitedRequest(HttpServletRequest request, long maxBytes) {
			super(request);
			this.maxBytes = maxBytes;
		}

		@Override
		public ServletInputStream getInputStream() throws IOException {
			return new SizeLimitedInputStream(super.getInputStream(), maxBytes);
		}
	}

	private static class SizeLimitedInputStream extends ServletInputStream {

		private final ServletInputStream delegate;
		private final long maxBytes;
		private long readBytes;

		SizeLimitedInputStream(ServletInputStream delegate, long maxBytes) {
			this.delegate = delegate;
			this.maxBytes = maxBytes;
		}

		@Override
		public int read() throws IOException {
			int value = delegate.read();
			if (value != -1) {
				count(1);
			}
			return value;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int read = delegate.read(buffer, offset, length);
			if (read > 0) {
				count(read);
			}
			return read;
		}

		private void count(int bytes) throws IOException {
			readBytes += bytes;
			if (readBytes > maxBytes) {
				throw new IOException("요청 본문이 허용 크기(" + maxBytes + "바이트)를 넘었습니다.");
			}
		}

		@Override
		public boolean isFinished() {
			return delegate.isFinished();
		}

		@Override
		public boolean isReady() {
			return delegate.isReady();
		}

		@Override
		public void setReadListener(ReadListener listener) {
			delegate.setReadListener(listener);
		}
	}
}
