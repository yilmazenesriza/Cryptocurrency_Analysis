import { useEffect, useRef } from 'react'
import { createChart } from 'lightweight-charts'

export default function CandleChart({ candles = [], height = 360 }) {
  const containerRef = useRef(null)
  const chartRef = useRef(null)

  useEffect(() => {
    if (!containerRef.current) return

    const chart = createChart(containerRef.current, {
      height,
      layout: {
        background: { color: 'transparent' },
        textColor: '#9aa3b5',
        fontFamily: 'DM Sans, sans-serif',
      },
      grid: {
        vertLines: { color: 'rgba(255,255,255,0.04)' },
        horzLines: { color: 'rgba(255,255,255,0.04)' },
      },
      rightPriceScale: { borderColor: 'rgba(255,255,255,0.08)' },
      timeScale: { borderColor: 'rgba(255,255,255,0.08)', timeVisible: true },
      crosshair: {
        vertLine: { color: 'rgba(61, 214, 168, 0.35)' },
        horzLine: { color: 'rgba(61, 214, 168, 0.35)' },
      },
    })

    const series = chart.addCandlestickSeries({
      upColor: '#3dd6a8',
      downColor: '#ff6b6b',
      borderUpColor: '#3dd6a8',
      borderDownColor: '#ff6b6b',
      wickUpColor: '#3dd6a8',
      wickDownColor: '#ff6b6b',
    })

    const volumeSeries = chart.addHistogramSeries({
      priceFormat: { type: 'volume' },
      priceScaleId: 'vol',
    })
    chart.priceScale('vol').applyOptions({
      scaleMargins: { top: 0.8, bottom: 0 },
    })

    chartRef.current = { chart, series, volumeSeries }

    const ro = new ResizeObserver(() => {
      if (containerRef.current) {
        chart.applyOptions({ width: containerRef.current.clientWidth })
      }
    })
    ro.observe(containerRef.current)

    return () => {
      ro.disconnect()
      chart.remove()
      chartRef.current = null
    }
  }, [height])

  useEffect(() => {
    if (!chartRef.current || !candles?.length) return
    const data = candles.map((c) => ({
      time: c.time,
      open: c.open,
      high: c.high,
      low: c.low,
      close: c.close,
    }))
    const volumes = candles.map((c) => ({
      time: c.time,
      value: c.volume,
      color: c.close >= c.open ? 'rgba(61, 214, 168, 0.35)' : 'rgba(255, 107, 107, 0.35)',
    }))
    chartRef.current.series.setData(data)
    chartRef.current.volumeSeries.setData(volumes)
    chartRef.current.chart.timeScale().fitContent()
  }, [candles])

  return <div className="chart-shell" ref={containerRef} />
}
