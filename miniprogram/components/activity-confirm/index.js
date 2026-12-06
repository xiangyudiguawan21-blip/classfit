Component({
  properties: {
    dialog: { type: Object, value: null },
  },
  methods: {
    stop() {},
    cancel() { this.triggerEvent('cancel') },
    confirm() { this.triggerEvent('confirm') },
  },
})
