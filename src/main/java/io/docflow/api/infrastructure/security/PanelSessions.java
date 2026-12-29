package io.docflow.api.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * The client dashboard and the admin panel share one browser session but are separate logins:
 * each keeps its login and its CSRF token under its own session attribute, so one browser can
 * be logged in to both, and logging out of (or being thrown out of) one leaves the other alone.
 * Ending a login therefore removes that panel's attributes; it never invalidates the session.
 */
public enum PanelSessions {

    DASHBOARD("DOCFLOW_DASHBOARD_LOGIN", "DOCFLOW_DASHBOARD_CSRF"),
    ADMIN("DOCFLOW_ADMIN_LOGIN", "DOCFLOW_ADMIN_CSRF");

    private final String loginAttribute;
    private final String csrfAttribute;

    PanelSessions(String loginAttribute, String csrfAttribute) {
        this.loginAttribute = loginAttribute;
        this.csrfAttribute = csrfAttribute;
    }

    public String loginAttribute() {
        return loginAttribute;
    }

    public HttpSessionSecurityContextRepository contextRepository() {
        HttpSessionSecurityContextRepository repository = new HttpSessionSecurityContextRepository();
        repository.setSpringSecurityContextKey(loginAttribute);
        return repository;
    }

    public HttpSessionCsrfTokenRepository csrfRepository() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        repository.setSessionAttributeName(csrfAttribute);
        return repository;
    }

    /** Ends this panel's login in the request's session, if there is one. */
    public void endLogin(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(loginAttribute);
            session.removeAttribute(csrfAttribute);
        }
    }
}
