package com.trademaster.demo

/**
 * Immutable accounting state for one portfolio position.
 * Cost basis includes acquisition fees; sale fees are deducted from proceeds.
 */
internal data class PortfolioPositionBalance(
    val quantity: Double = 0.0,
    val costBasis: Double = 0.0
) {
    val averageCost: Double
        get() = if (quantity > 0.0) costBasis / quantity else 0.0
}

internal data class PortfolioPositionUpdate(
    val balance: PortfolioPositionBalance,
    val realizedPnl: Double
)

internal object PortfolioPositionAccounting {
    fun buy(
        current: PortfolioPositionBalance,
        quantity: Double,
        price: Double,
        fee: Double
    ): PortfolioPositionUpdate? {
        if (!isValidBalance(current) ||
            !quantity.isFinite() || quantity <= 0.0 ||
            !price.isFinite() || price <= 0.0 ||
            !fee.isFinite() || fee < 0.0
        ) return null

        val gross = quantity * price
        val acquisitionCost = gross + fee
        val nextQuantity = current.quantity + quantity
        val nextCost = current.costBasis + acquisitionCost
        if (!gross.isFinite() || !acquisitionCost.isFinite() ||
            !nextQuantity.isFinite() || !nextCost.isFinite()
        ) return null

        return PortfolioPositionUpdate(
            PortfolioPositionBalance(nextQuantity, nextCost),
            realizedPnl = 0.0
        )
    }

    fun sell(
        current: PortfolioPositionBalance,
        quantity: Double,
        price: Double,
        fee: Double
    ): PortfolioPositionUpdate? {
        if (!isValidBalance(current) ||
            current.quantity <= 0.0 ||
            !quantity.isFinite() || quantity <= 0.0 ||
            quantity > current.quantity + 1e-8 ||
            !price.isFinite() || price <= 0.0 ||
            !fee.isFinite() || fee < 0.0
        ) return null

        val sold = quantity.coerceAtMost(current.quantity)
        val gross = sold * price
        if (!gross.isFinite() || fee >= gross) return null

        val averageCost = current.costBasis / current.quantity
        val removedCost = if (sold >= current.quantity) current.costBasis else sold * averageCost
        val netProceeds = gross - fee
        val realized = netProceeds - removedCost
        val remainingQuantity = (current.quantity - sold).coerceAtLeast(0.0)
        val remainingCost = if (remainingQuantity <= 1e-8) 0.0
            else (current.costBasis - removedCost).coerceAtLeast(0.0)

        if (!averageCost.isFinite() || !removedCost.isFinite() ||
            !netProceeds.isFinite() || !realized.isFinite() ||
            !remainingQuantity.isFinite() || !remainingCost.isFinite()
        ) return null

        return PortfolioPositionUpdate(
            PortfolioPositionBalance(remainingQuantity, remainingCost),
            realizedPnl = realized
        )
    }

    private fun isValidBalance(balance: PortfolioPositionBalance): Boolean =
        balance.quantity.isFinite() && balance.quantity >= 0.0 &&
            balance.costBasis.isFinite() && balance.costBasis >= 0.0 &&
            (balance.quantity > 0.0 || balance.costBasis == 0.0)
}
