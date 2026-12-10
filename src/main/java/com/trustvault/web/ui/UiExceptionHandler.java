package com.trustvault.web.ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.common.ForbiddenException;
import com.trustvault.common.NotFoundException;
import com.trustvault.common.VaultException;

/**
 * Turns service exceptions into plain error pages. The pages reveal nothing: a stranger
 * probing a real document id sees exactly the same 404 as for an id that never existed.
 */
@ControllerAdvice(basePackages = "com.trustvault.web.ui")
public class UiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(UiExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ModelAndView notFound() {
        return page("error/404", HttpStatus.NOT_FOUND, null);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ModelAndView forbidden(ForbiddenException e) {
        return page("error/403", HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler({BadRequestException.class, ConflictException.class})
    public ModelAndView badRequest(VaultException e) {
        return page("error/400", HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DataAccessException.class)
    public ModelAndView unavailable(DataAccessException e) {
        log.error("Database error while handling a page request", e);
        return page("error/503", HttpStatus.SERVICE_UNAVAILABLE, null);
    }

    private static ModelAndView page(String view, HttpStatus status, String message) {
        ModelAndView mav = new ModelAndView(view);
        mav.setStatus(status);
        mav.addObject("message", message);
        return mav;
    }
}
