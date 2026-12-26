flow(type: 'own-name', name: 'Read the own name', module: 'Accounts', supports: 'local') {
    step('name') {
        check api(GET, "${attribute('openid')}/userinfo").body.name == 'Demo User', 'unexpected name'
    }
}
