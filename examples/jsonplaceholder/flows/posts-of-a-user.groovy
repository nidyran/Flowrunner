flow(type: 'posts-of-a-user', name: 'Posts of a user', module: 'Practice API') {
    step('user', name: 'Read a user') {
        def response = api GET, '/users/1'
        check response.body.email.contains('@'), 'the user has no e-mail address'
        save id: response.body.id
    }
    step('posts', name: 'Read their posts') {
        def response = api GET, '/posts', query: [userId: steps.user.id]
        check !response.body.isEmpty(), 'the user has no post'
        check response.body.every { it.userId == steps.user.id }, 'a post belongs to someone else'
        info "${response.body.size()} posts"
    }
}
