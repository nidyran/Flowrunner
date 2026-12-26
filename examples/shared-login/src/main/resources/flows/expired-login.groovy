flow(type: 'expired-login', name: 'Go on after the login expired', module: 'Accounts', supports: 'short-lived') {
    def profile = "${attribute('openid')}/userinfo"

    step('before', name: 'The login works') {
        api GET, profile
    }
    step('expired', name: 'It is refused once it expired') {
        pause '7s'
        api GET, profile, expect: [401]
    }
    step('renewed', name: 'Any other request renews it') {
        check api(GET, profile).body.preferred_username == attribute('username'), 'this is the profile of someone else'
    }
}
