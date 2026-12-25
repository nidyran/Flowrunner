import dev.flowrunner.execution.ExecutionContext

flow(type: 'sign-in', name: 'Sign in and out', module: 'Accounts', isolated: true) {
    def openid = attribute('openid')

    step('anonymous', name: 'The profile needs a login') {
        api GET, "${openid}/userinfo", expect: [401]
    }
    step('login', name: 'Log in') {
        def response = api POST, "${openid}/token", expect: [200], form: [
                grant_type: 'password', client_id: 'flowrunner', scope: 'openid',
                username  : attribute('username'), password: attribute('password')]
        // From here on, every request of the session carries the token
        ExecutionContext.current().state.accessToken = response.body.access_token
    }
    step('profile', name: 'Read the profile') {
        def response = api GET, "${openid}/userinfo"
        check response.body.preferred_username == attribute('username'), 'this is the profile of someone else'
    }
    step('forget', name: 'A blank session is anonymous again') {
        incognito()
        api GET, "${openid}/userinfo", expect: [401]
    }
}
