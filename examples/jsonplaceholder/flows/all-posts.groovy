flow(type: 'all-posts', name: 'All posts, page by page', module: 'Practice API') {
    step('pages') {
        // 100 posts: three full pages and a shorter one
        def posts = apiPages GET, '/posts', page: '_page', size: '_limit', firstPage: 1, pageSize: 30
        check posts.size() == 100, "expected 100 posts, got ${posts.size()}"
        check posts*.id.toSet().size() == 100, 'a post was returned twice'
    }
}
