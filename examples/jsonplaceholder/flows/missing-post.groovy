flow(type: 'missing-post', name: 'A missing post is reported', module: 'Practice API') {
    step('missing') {
        def response = api GET, '/posts/999999', expect: [404]
        check response.status == 404, "expected 404, got ${response.status}"
    }
}
