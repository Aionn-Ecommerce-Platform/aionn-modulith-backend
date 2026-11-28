-- Google is the only supported social provider; remove legacy Facebook demo links.
DELETE FROM social_accounts WHERE provider = 'FACEBOOK';
