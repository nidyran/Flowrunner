// No login here: the KeycloakAuthenticator made it, for this flow or for the one before
flow(type: 'own-profile', name: 'Read the own profile', module: 'Accounts', supports: 'local') {
    step('profile') {
        def response = api GET, "${attribute('openid')}/userinfo"
        check response.body.preferred_username == attribute('username'), 'this is the profile of someone else'
    }
}
