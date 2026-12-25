flow(type: 'wrong-password', name: 'A wrong password is refused', module: 'Accounts', isolated: true) {
    step('refused') {
        def response = api POST, "${attribute('openid')}/token", expect: [401], form: [
                grant_type: 'password', client_id: 'flowrunner', username: attribute('username'), password: 'not-the-password']
        check response.body.error == 'invalid_grant', "unexpected error ${response.body.error}"
    }
}
