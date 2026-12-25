flow(type: 'bundled-greeting', name: 'Bundled greeting', params: [name: [description: 'Who to greet', defaultValue: 'Alice']]) {
    step('greet') {
        info "Hello ${params.name} from ${path}"
    }
}
