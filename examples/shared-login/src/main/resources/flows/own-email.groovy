flow(type: 'own-email', name: 'Read the own email address', module: 'Accounts', supports: 'local') {
    step('email') {
        check api(GET, "${attribute('openid')}/userinfo").body.email == 'demo@example.com', 'unexpected address'
    }
}
