const { catalogList, venueDisplay } = require('../../../services/transaction-page')

catalogList({ path: '/venue/list', decorate: venueDisplay })
