const { catalogList, courseDisplay, courseTypes } = require('../../../services/transaction-page')

catalogList({ path: '/course/list', decorate: courseDisplay, types: courseTypes })
