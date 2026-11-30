/**
 * What an email address looks like before anybody is asked: something, an @,
 * a domain with a dot and at least two letters after it. The server's own
 * check is the last word; this is the form saying it first, in the page's
 * language.
 */
export const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
