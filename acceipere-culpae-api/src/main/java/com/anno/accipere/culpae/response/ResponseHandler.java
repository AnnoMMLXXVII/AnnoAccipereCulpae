package com.anno.accipere.culpae.response;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Interface to handle the ResponseEntity return types<br>
 * 
 * @param <T>
 */
public interface ResponseHandler<T> {

	ResponseEntity<List<T>> ofList(Optional<List<T>> opt); // used for custom implementations

	static <T> ResponseEntity<List<T>> ofListResponse(Optional<List<T>> opt) {
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	static <T> ResponseEntity<T> ofEntityResponse(Optional<T> opt) {
		if (opt.isPresent()) {
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return ResponseEntity.badRequest().build();
	}

}
